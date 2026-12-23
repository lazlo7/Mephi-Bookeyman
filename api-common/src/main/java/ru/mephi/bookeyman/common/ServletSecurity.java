package ru.mephi.bookeyman.common;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;

public final class ServletSecurity {
    private ServletSecurity() {}

    public static SecurityFilterChain configure(
            HttpSecurity http, ObjectMapper json, String... publicPosts) throws Exception {
        var roles = new JwtGrantedAuthoritiesConverter();
        roles.setAuthoritiesClaimName("role");
        roles.setAuthorityPrefix("ROLE_");
        var converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(roles);
        AuthenticationEntryPoint unauthorized =
                (request, response, ex) -> {
                    response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
                    writeError(response, json, HttpStatus.UNAUTHORIZED);
                };

        return http.csrf(csrf -> csrf.disable())
                .sessionManagement(
                        session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(
                        auth -> {
                            auth.dispatcherTypeMatchers(DispatcherType.ERROR).permitAll();
                            auth.requestMatchers(
                                            HttpMethod.GET,
                                            "/v3/api-docs/**",
                                            "/v3/api-docs.yaml",
                                            "/swagger-ui.html",
                                            "/swagger-ui/**")
                                    .permitAll();
                            if (publicPosts.length > 0) {
                                auth.requestMatchers(HttpMethod.POST, publicPosts).permitAll();
                            }
                            auth.anyRequest().authenticated();
                        })
                .exceptionHandling(
                        errors ->
                                errors.authenticationEntryPoint(unauthorized)
                                        .accessDeniedHandler(
                                                (request, response, ex) ->
                                                        writeError(
                                                                response,
                                                                json,
                                                                HttpStatus.FORBIDDEN)))
                .oauth2ResourceServer(
                        server ->
                                server.authenticationEntryPoint(unauthorized)
                                        .jwt(jwt -> jwt.jwtAuthenticationConverter(converter)))
                .build();
    }

    private static void writeError(
            HttpServletResponse response, ObjectMapper json, HttpStatus status) throws IOException {
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        json.writeValue(response.getOutputStream(), ApiError.of(status));
    }
}
