package ru.mephi.bookeyman.booking.user;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import java.util.UUID;
import javax.crypto.SecretKey;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.security.web.SecurityFilterChain;
import ru.mephi.bookeyman.common.ApiExceptionHandler;
import ru.mephi.bookeyman.common.JwtSupport;
import ru.mephi.bookeyman.common.ServletSecurity;
import ru.mephi.bookeyman.common.ServletTraceFilter;

@Configuration
@EnableMethodSecurity
@Import({ApiExceptionHandler.class, ServletTraceFilter.class})
public class SecurityConfig {
    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    SecretKey jwtKey(@Value("${JWT_SECRET}") String secret) {
        return JwtSupport.key(secret);
    }

    @Bean
    JwtEncoder jwtEncoder(SecretKey key) {
        return new NimbusJwtEncoder(new ImmutableSecret<>(key));
    }

    @Bean
    JwtDecoder jwtDecoder(SecretKey key, UserRepository users) {
        var decoder = NimbusJwtDecoder.withSecretKey(key).build();
        decoder.setJwtValidator(
                new DelegatingOAuth2TokenValidator<>(
                        JwtSupport.validator(), jwt -> validateUser(jwt, users)));
        return decoder;
    }

    private OAuth2TokenValidatorResult validateUser(Jwt jwt, UserRepository users) {
        if (jwt.getSubject() != null && jwt.getClaim("version") instanceof Number version) {
            try {
                if (users.existsByIdAndVersion(
                        UUID.fromString(jwt.getSubject()), version.longValue())) {
                    return OAuth2TokenValidatorResult.success();
                }
            } catch (IllegalArgumentException ex) {
                // Invalid subject.
            }
        }
        return OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token"));
    }

    @Bean
    SecurityFilterChain security(HttpSecurity http, ObjectMapper json) throws Exception {
        return ServletSecurity.configure(http, json, "/user/register", "/user/auth");
    }
}
