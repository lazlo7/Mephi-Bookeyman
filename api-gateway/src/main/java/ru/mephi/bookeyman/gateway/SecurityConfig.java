package ru.mephi.bookeyman.gateway;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.oauth2.jwt.NimbusReactiveJwtDecoder;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.security.web.server.ServerAuthenticationEntryPoint;
import reactor.core.publisher.Mono;
import ru.mephi.bookeyman.common.ApiError;
import ru.mephi.bookeyman.common.JwtSupport;

@Configuration
public class SecurityConfig {
    @Bean
    ReactiveJwtDecoder jwtDecoder(@Value("${JWT_SECRET}") String secret) {
        var decoder = NimbusReactiveJwtDecoder.withSecretKey(JwtSupport.key(secret)).build();
        decoder.setJwtValidator(JwtSupport.validator());
        return decoder;
    }

    @Bean
    SecurityWebFilterChain security(ServerHttpSecurity http, ObjectMapper json) throws IOException {
        byte[] error = json.writeValueAsBytes(ApiError.of(HttpStatus.UNAUTHORIZED));
        ServerAuthenticationEntryPoint unauthorized =
                (exchange, ex) -> {
                    var response = exchange.getResponse();
                    response.setStatusCode(HttpStatus.UNAUTHORIZED);
                    response.getHeaders().set(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
                    response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
                    return response.writeWith(Mono.just(response.bufferFactory().wrap(error)));
                };
        return http.csrf(ServerHttpSecurity.CsrfSpec::disable)
                .authorizeExchange(
                        auth ->
                                auth.pathMatchers(
                                                HttpMethod.POST,
                                                "/api/users/register",
                                                "/api/users/auth")
                                        .permitAll()
                                        .anyExchange()
                                        .authenticated())
                .exceptionHandling(errors -> errors.authenticationEntryPoint(unauthorized))
                .oauth2ResourceServer(
                        server ->
                                server.authenticationEntryPoint(unauthorized)
                                        .jwt(Customizer.withDefaults()))
                .build();
    }
}
