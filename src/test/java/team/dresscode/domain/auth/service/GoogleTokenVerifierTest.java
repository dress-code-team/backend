package team.dresscode.domain.auth.service;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.util.List;

import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;

import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GoogleTokenVerifierTest {
    private static final KeyPair KEYS = keys();

    @Test
    void acceptsValidToken() {
        var token = token(KEYS, "https://accounts.google.com", "client", Instant.now().plusSeconds(600));
        assertThat(verifier("client").verify(token)).isEqualTo(new GoogleUser("google-sub", null));
    }

    @Test
    void rejectsWrongIssuerAudienceExpiryAndSignature() {
        var later = Instant.now().plusSeconds(600);
        var issuer = "https://accounts.google.com";
        rejects("client", token(KEYS, "https://example.com", "client", later));
        rejects("client", token(KEYS, issuer, "other-client", later));
        rejects("client", token(KEYS, issuer, "client", Instant.now().minusSeconds(600)));
        rejects("client", token(keys(), issuer, "client", later));
        rejects("", token(KEYS, issuer, "client", later));
    }

    private static void rejects(String clientId, String token) {
        assertThatThrownBy(() -> verifier(clientId).verify(token)).isInstanceOf(InvalidTokenException.class);
    }

    private static GoogleTokenVerifier verifier(String clientId) {
        var decoder = NimbusJwtDecoder.withPublicKey((RSAPublicKey) KEYS.getPublic()).build();
        decoder.setJwtValidator(NimbusGoogleTokenVerifier.validator(clientId));
        return new NimbusGoogleTokenVerifier(decoder);
    }

    private static String token(KeyPair keys, String issuer, String audience, Instant expiresAt) {
        var jwk = new RSAKey.Builder((RSAPublicKey) keys.getPublic())
                .privateKey((RSAPrivateKey) keys.getPrivate()).build();
        var claims = JwtClaimsSet.builder().issuer(issuer).subject("google-sub").audience(List.of(audience))
                .issuedAt(expiresAt.minusSeconds(3600)).expiresAt(expiresAt).build();
        return new NimbusJwtEncoder(new ImmutableJWKSet<>(new JWKSet(jwk)))
                .encode(JwtEncoderParameters.from(claims)).getTokenValue();
    }

    private static KeyPair keys() {
        try {
            var generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            return generator.generateKeyPair();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
