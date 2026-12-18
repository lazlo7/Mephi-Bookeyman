package ru.mephi.bookeyman.booking.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.HttpHeaders.AUTHORIZATION;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import ru.mephi.bookeyman.booking.user.UserDtos.CreateUser;
import ru.mephi.bookeyman.booking.user.UserDtos.Credentials;

@SpringBootTest(
        properties = {
            "eureka.client.enabled=false",
            "JWT_SECRET=MTIzNDU2Nzg5MDEyMzQ1Njc4OTAxMjM0NTY3ODkwMTI="
        })
@AutoConfigureMockMvc
@ActiveProfiles("demo")
class UserApiTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JwtDecoder decoder;
    @Autowired JwtEncoder encoder;
    @Autowired UserRepository users;
    @Autowired PasswordEncoder passwords;

    @Test
    void registrationAlwaysCreatesUserAndReturnsOneHourToken() throws Exception {
        var request =
                """
                {"username":"alice","password":"password-1","role":"ADMIN"}
                """;
        var result =
                mvc.perform(post("/user/register").contentType(APPLICATION_JSON).content(request))
                        .andExpect(status().isCreated());
        var token = token(result);
        var jwt = decoder.decode(token);
        var saved = users.findByUsername("alice").orElseThrow();

        assertThat(jwt.getSubject()).isEqualTo(saved.getId().toString());
        assertThat(jwt.getClaimAsString("role")).isEqualTo("USER");
        assertThat(Duration.between(jwt.getIssuedAt(), jwt.getExpiresAt()))
                .isEqualTo(Duration.ofHours(1));
        assertThat(passwords.matches("password-1", saved.getPassword())).isTrue();
        mvc.perform(get("/user").header(AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
    }

    @Test
    void duplicateUsernameReturnsConflict() throws Exception {
        mvc.perform(
                        post("/user/register")
                                .contentType(APPLICATION_JSON)
                                .content(
                                        json.writeValueAsBytes(
                                                new Credentials("admin", "some-password"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409));
    }

    @Test
    void rejectsInvalidInputIncludingOversizedUtf8Password() throws Exception {
        for (String password : new String[] {"short", " ".repeat(9), "я".repeat(37)}) {
            mvc.perform(
                            post("/user/register")
                                    .contentType(APPLICATION_JSON)
                                    .content(
                                            json.writeValueAsBytes(
                                                    new Credentials("invalid", password))))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.status").value(400));
        }
    }

    @Test
    void badCredentialsDoNotRevealAccountExistence() throws Exception {
        for (String name : new String[] {"admin", "missing"}) {
            login(name, "bad-password")
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.message").value("Invalid username or password"));
        }
    }

    @Test
    void rejectsMissingInvalidAndExpiredTokens() throws Exception {
        var valid = decoder.decode(token(login("admin", "demo-admin").andExpect(status().isOk())));
        var expiredClaims =
                JwtClaimsSet.builder()
                        .claims(claims -> claims.putAll(valid.getClaims()))
                        .issuedAt(Instant.now().minusSeconds(3601))
                        .expiresAt(Instant.now().minusSeconds(1))
                        .build();
        var expired =
                encoder.encode(
                                JwtEncoderParameters.from(
                                        JwsHeader.with(MacAlgorithm.HS256).build(), expiredClaims))
                        .getTokenValue();

        mvc.perform(get("/user"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
        for (String value : new String[] {"invalid", expired}) {
            mvc.perform(get("/user").header(AUTHORIZATION, "Bearer " + value))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.status").value(401));
        }
    }

    @Test
    void administratorManagesUsersAndChangesInvalidateBookingTokens() throws Exception {
        String admin = "Bearer " + token(login("admin", "demo-admin").andExpect(status().isOk()));
        var request = new CreateUser("staff", "password-2", Role.USER);
        var result =
                mvc.perform(
                                post("/user")
                                        .header(AUTHORIZATION, admin)
                                        .contentType(APPLICATION_JSON)
                                        .content(json.writeValueAsBytes(request)))
                        .andExpect(status().isCreated())
                        .andExpect(jsonPath("$.password").doesNotExist());
        String id = field(result, "id");
        mvc.perform(get("/user/{id}", id).header(AUTHORIZATION, admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("staff"));
        String original =
                "Bearer " + token(login("staff", "password-2").andExpect(status().isOk()));
        mvc.perform(
                        patch("/user")
                                .param("id", id)
                                .header(AUTHORIZATION, original)
                                .contentType(APPLICATION_JSON)
                                .content("{\"role\":\"ADMIN\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(
                        patch("/user")
                                .param("id", id)
                                .header(AUTHORIZATION, admin)
                                .contentType(APPLICATION_JSON)
                                .content(
                                        """
                        {"role":"ADMIN","password":"password-3","username":"staff2"}
                        """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("ADMIN"));
        mvc.perform(get("/user").header(AUTHORIZATION, original))
                .andExpect(status().isUnauthorized());
        String updated =
                "Bearer " + token(login("staff2", "password-3").andExpect(status().isOk()));
        mvc.perform(get("/user").header(AUTHORIZATION, updated))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].password").doesNotExist());
        mvc.perform(delete("/user").param("id", id).header(AUTHORIZATION, admin))
                .andExpect(status().isNoContent());
        mvc.perform(get("/user").header(AUTHORIZATION, updated))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/user/{id}", id).header(AUTHORIZATION, admin))
                .andExpect(status().isNotFound());
    }

    private ResultActions login(String username, String password) throws Exception {
        return mvc.perform(
                post("/user/auth")
                        .contentType(APPLICATION_JSON)
                        .content(json.writeValueAsBytes(new Credentials(username, password))));
    }

    private String token(ResultActions result) throws Exception {
        return field(result, "token");
    }

    private String field(ResultActions result, String name) throws Exception {
        return json.readTree(result.andReturn().getResponse().getContentAsByteArray())
                .get(name)
                .asText();
    }
}
