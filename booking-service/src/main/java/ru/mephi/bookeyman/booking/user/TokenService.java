package ru.mephi.bookeyman.booking.user;

import java.time.Duration;
import java.time.Instant;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;
import ru.mephi.bookeyman.booking.user.UserDtos.TokenResponse;
import ru.mephi.bookeyman.common.JwtSupport;

@Service
public class TokenService {
    private final JwtEncoder encoder;

    public TokenService(JwtEncoder encoder) {
        this.encoder = encoder;
    }

    public TokenResponse issue(User user) {
        Instant now = Instant.now();
        var claims =
                JwtClaimsSet.builder()
                        .issuer(JwtSupport.ISSUER)
                        .subject(user.getId().toString())
                        .issuedAt(now)
                        .expiresAt(now.plus(Duration.ofHours(1)))
                        .claim("role", user.getRole().name())
                        .claim("version", user.getVersion())
                        .build();
        return new TokenResponse(sign(claims));
    }

    public String issueServiceToken() {
        Instant now = Instant.now();
        return sign(
                JwtClaimsSet.builder()
                        .issuer(JwtSupport.ISSUER)
                        .subject(JwtSupport.ISSUER)
                        .issuedAt(now)
                        .expiresAt(now.plusSeconds(60))
                        .claim("role", "INTERNAL")
                        .build());
    }

    private String sign(JwtClaimsSet claims) {
        var header = JwsHeader.with(MacAlgorithm.HS256).build();
        return encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }
}
