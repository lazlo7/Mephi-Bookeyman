package ru.mephi.bookeyman.hotel.catalog;

import static org.springframework.http.HttpHeaders.AUTHORIZATION;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import ru.mephi.bookeyman.common.JwtSupport;

@SpringBootTest(properties = {"eureka.client.enabled=false", "JWT_SECRET=" + HotelApiTest.SECRET})
@AutoConfigureMockMvc
abstract class HotelApiTest {
    static final String SECRET = "MTIzNDU2Nzg5MDEyMzQ1Njc4OTAxMjM0NTY3ODkwMTI=";
    static final String HOTELS = "/api/hotels";
    static final String ROOMS = "/api/rooms";
    static final String ADMIN = bearer("ADMIN");
    static final String USER = bearer("USER");

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired HotelRepository hotels;
    @Autowired RoomRepository rooms;
    @Autowired ReservationRepository reservations;

    @BeforeEach
    void reset() {
        reservations.deleteAllInBatch();
        rooms.deleteAllInBatch();
        hotels.deleteAllInBatch();
    }

    ResultActions send(String token, MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request.header(AUTHORIZATION, token));
    }

    long create(String path, Object body) throws Exception {
        var result =
                send(
                                ADMIN,
                                post(path)
                                        .contentType(APPLICATION_JSON)
                                        .content(json.writeValueAsBytes(body)))
                        .andExpect(status().isCreated())
                        .andReturn();
        return json.readTree(result.getResponse().getContentAsByteArray()).get("id").asLong();
    }

    static String bearer(String role) {
        var encoder = new NimbusJwtEncoder(new ImmutableSecret<>(JwtSupport.key(SECRET)));
        var claims =
                JwtClaimsSet.builder()
                        .issuer(JwtSupport.ISSUER)
                        .subject("INTERNAL".equals(role) ? JwtSupport.ISSUER : "test")
                        .expiresAt(Instant.now().plusSeconds(3600))
                        .claim("role", role)
                        .build();
        var header = JwsHeader.with(MacAlgorithm.HS256).build();
        return "Bearer "
                + encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }
}
