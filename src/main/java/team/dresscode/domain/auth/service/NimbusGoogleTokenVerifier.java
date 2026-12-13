package team.dresscode.domain.auth.service;

import java.util.List;
import java.util.Set;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.stereotype.Component;

@Component
class NimbusGoogleTokenVerifier implements GoogleTokenVerifier {
    private static final Set<String> ISSUERS = Set.of("accounts.google.com", "https://accounts.google.com");

    private final JwtDecoder decoder;

    @Autowired
    NimbusGoogleTokenVerifier(@Value("${auth.google.client-id}") String clientId) {
        var google = NimbusJwtDecoder.withJwkSetUri("https://www.googleapis.com/oauth2/v3/certs").build();
        google.setJwtValidator(validator(clientId));
        this.decoder = google;
    }

    NimbusGoogleTokenVerifier(JwtDecoder decoder) {
        this.decoder = decoder;
    }

    /** client ID가 비어 있으면 모든 토큰을 거부한다. */
    static OAuth2TokenValidator<Jwt> validator(String clientId) {
        return new DelegatingOAuth2TokenValidator<>(
                new JwtTimestampValidator(),
                new JwtClaimValidator<Object>("exp", exp -> exp != null),
                new JwtClaimValidator<Object>("iss", iss -> iss != null && ISSUERS.contains(iss.toString())),
                new JwtClaimValidator<List<String>>("aud",
                        aud -> !clientId.isBlank() && aud != null && aud.contains(clientId)),
                new JwtClaimValidator<String>("sub", sub -> sub != null && !sub.isBlank()));
    }

    @Override
    public GoogleUser verify(String idToken) {
        try {
            var jwt = decoder.decode(idToken);
            return new GoogleUser(jwt.getSubject(), jwt.getClaimAsString("name"));
        } catch (BadJwtException e) {
            // 공개키를 가져오지 못한 경우는 토큰 문제가 아니므로 그대로 던져 500이 되게 한다.
            throw new InvalidTokenException();
        }
    }
}
