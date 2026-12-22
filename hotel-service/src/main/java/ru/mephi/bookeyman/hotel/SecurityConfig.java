package ru.mephi.bookeyman.hotel;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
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
    JwtDecoder jwtDecoder(@Value("${JWT_SECRET}") String secret) {
        var decoder = NimbusJwtDecoder.withSecretKey(JwtSupport.key(secret)).build();
        decoder.setJwtValidator(JwtSupport.validator(Set.of("ADMIN", "USER", "INTERNAL")));
        return decoder;
    }

    @Bean
    SecurityFilterChain security(HttpSecurity http, ObjectMapper json) throws Exception {
        return ServletSecurity.configure(http, json);
    }
}
