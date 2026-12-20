package ru.mephi.bookeyman.common;

import java.time.Duration;
import java.util.Base64;
import java.util.Set;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;

public final class JwtSupport {
    public static final String ISSUER = "booking-service";

    private JwtSupport() {}

    public static SecretKey key(String secret) {
        byte[] bytes = Base64.getDecoder().decode(secret);
        if (bytes.length < 32) {
            throw new IllegalArgumentException(
                    "JWT_SECRET must contain at least 32 bytes before Base64 encoding");
        }
        return new SecretKeySpec(bytes, "HmacSHA256");
    }

    public static OAuth2TokenValidator<Jwt> validator() {
        return validator(Set.of("ADMIN", "USER"));
    }

    public static OAuth2TokenValidator<Jwt> validator(Set<String> roles) {
        return new DelegatingOAuth2TokenValidator<>(
                new JwtTimestampValidator(Duration.ZERO),
                new JwtIssuerValidator(ISSUER),
                new JwtClaimValidator<>("exp", value -> value != null),
                new JwtClaimValidator<String>("sub", value -> value != null && !value.isBlank()),
                new JwtClaimValidator<String>(
                        "role", role -> role != null && roles.contains(role)));
    }
}
