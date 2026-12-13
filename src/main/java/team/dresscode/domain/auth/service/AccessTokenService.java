package team.dresscode.domain.auth.service;

import java.time.Duration;
import java.time.Instant;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

@Service
public class AccessTokenService {
    public static final String ISSUER = "dress-code-api";

    private final JwtEncoder encoder;
    private final Duration ttl;

    AccessTokenService(JwtEncoder encoder, @Value("${auth.access-token-ttl}") Duration ttl) {
        this.encoder = encoder;
        this.ttl = ttl;
    }

    /** sessionId는 로그아웃할 세션을 가리킨다. 개발용 토큰처럼 세션이 없으면 null이다. */
    public String issue(long userId, Long sessionId) {
        var now = Instant.now();
        var builder = JwtClaimsSet.builder()
                .issuer(ISSUER)
                .subject(Long.toString(userId))
                .issuedAt(now)
                .expiresAt(now.plus(ttl));
        if (sessionId != null) {
            builder.claim("sid", sessionId);
        }
        var claims = builder.build();
        var header = JwsHeader.with(MacAlgorithm.HS256).build();
        return encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }
}
