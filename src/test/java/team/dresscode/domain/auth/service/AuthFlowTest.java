package team.dresscode.domain.auth.service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class AuthFlowTest {
    @MockitoBean GoogleTokenVerifier google;
    @MockitoBean GoogleCodeExchanger codes;
    @Autowired AuthService auth;
    @Autowired JdbcTemplate db;
    @LocalServerPort int port;

    private final String subject = "test-" + UUID.randomUUID();

    private AuthService.Tokens login() {
        when(codes.exchange("code", "uri")).thenReturn("id-token");
        when(google.verify("id-token")).thenReturn(new GoogleUser(subject, "다운"));
        return auth.loginWithGoogle("code", "uri").tokens();
    }

    private int status(String method, String path, String accessToken) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .method(method, HttpRequest.BodyPublishers.noBody());
        if (accessToken != null) {
            request.header("Authorization", "Bearer " + accessToken);
        }
        return HttpClient.newHttpClient().send(request.build(), HttpResponse.BodyHandlers.ofString()).statusCode();
    }

    private int userCount() {
        return db.queryForObject("SELECT COUNT(*) FROM users WHERE auth_subject = ?", Integer.class, subject);
    }

    @Test
    void sameGoogleAccountKeepsOneUser() {
        login();
        login();
        assertThat(userCount()).isEqualTo(1);
    }

    @Test
    void refreshTokenWorksOnlyOnce() {
        var first = login();
        var second = auth.refresh(first.refreshToken());
        assertThat(second.refreshToken()).isNotEqualTo(first.refreshToken());
        assertThatThrownBy(() -> auth.refresh(first.refreshToken())).isInstanceOf(InvalidTokenException.class);
    }

    @Test
    void expiredRefreshTokenIsRejected() {
        var tokens = login();
        db.update("UPDATE auth_sessions r JOIN users u ON u.user_id = r.user_id "
                + "SET r.expires_at = '2000-01-01' WHERE u.auth_subject = ?", subject);
        assertThatThrownBy(() -> auth.refresh(tokens.refreshToken())).isInstanceOf(InvalidTokenException.class);
    }

    @Test
    void accessTokenIsRequiredAndRejectedAfterUserIsDeleted() throws Exception {
        var tokens = login();
        assertThat(status("GET", "/test/protected", null)).isEqualTo(401);
        assertThat(status("GET", "/test/protected", "not-a-token")).isEqualTo(401);
        assertThat(status("GET", "/test/protected", tokens.accessToken())).isEqualTo(200);
        db.update("DELETE FROM users WHERE auth_subject = ?", subject);
        assertThat(status("GET", "/test/protected", tokens.accessToken())).isEqualTo(401);
        assertThatThrownBy(() -> auth.refresh(tokens.refreshToken())).isInstanceOf(InvalidTokenException.class);
    }

    @Test
    void devTokenIsUnavailableWithoutLocalProfile() throws Exception {
        assertThat(status("POST", "/dev/token", null)).isEqualTo(401);
        assertThat(status("POST", "/dev/token", login().accessToken())).isEqualTo(404);
    }
}
