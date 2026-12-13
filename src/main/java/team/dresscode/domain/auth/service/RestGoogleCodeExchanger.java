package team.dresscode.domain.auth.service;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Set;

import com.fasterxml.jackson.annotation.JsonProperty;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

@Component
class RestGoogleCodeExchanger implements GoogleCodeExchanger {
    static final String TOKEN_URI = "https://oauth2.googleapis.com/token";
    /** 사용자가 보낸 값이 원인인 오류. 그 밖의 오류는 서버 설정이나 구글 쪽 문제다. */
    private static final Set<String> USER_ERRORS = Set.of("invalid_grant", "redirect_uri_mismatch");

    record GoogleTokens(@JsonProperty("id_token") String idToken) {}

    record GoogleError(String error) {}

    private final RestClient client;
    private final String clientId;
    private final String clientSecret;

    @Autowired
    RestGoogleCodeExchanger(@Value("${auth.google.client-id}") String clientId,
            @Value("${auth.google.client-secret}") String clientSecret) {
        this(RestClient.builder().requestFactory(requestFactory()), clientId, clientSecret);
    }

    RestGoogleCodeExchanger(RestClient.Builder builder, String clientId, String clientSecret) {
        this.client = builder.build();
        this.clientId = clientId;
        this.clientSecret = clientSecret;
    }

    private static JdkClientHttpRequestFactory requestFactory() {
        var factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build());
        factory.setReadTimeout(Duration.ofSeconds(10));
        return factory;
    }

    @Override
    public String exchange(String code, String redirectUri) {
        if (clientId.isBlank() || clientSecret.isBlank()) {
            throw new IllegalStateException("Google OAuth client is not configured");
        }
        var form = new LinkedMultiValueMap<String, String>();
        form.add("code", code);
        form.add("client_id", clientId);
        form.add("client_secret", clientSecret);
        form.add("redirect_uri", redirectUri);
        form.add("grant_type", "authorization_code");
        try {
            var tokens = client.post().uri(TOKEN_URI)
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(form)
                    .retrieve()
                    .body(GoogleTokens.class);
            if (tokens == null || tokens.idToken() == null) {
                throw new IllegalStateException("Google token response has no id_token");
            }
            return tokens.idToken();
        } catch (HttpClientErrorException e) {
            var body = e.getResponseBodyAs(GoogleError.class);
            if (body != null && body.error() != null && USER_ERRORS.contains(body.error())) {
                throw new InvalidTokenException();
            }
            throw e;
        }
    }
}
