package team.dresscode.domain.auth.controller;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import team.dresscode.domain.auth.service.AccessTokenService;
import team.dresscode.domain.auth.service.AuthService;
import team.dresscode.domain.auth.service.GoogleCodeExchanger;
import team.dresscode.domain.auth.service.GoogleUser;
import team.dresscode.domain.auth.service.InvalidTokenException;
import team.dresscode.domain.auth.service.GoogleTokenVerifier;
import team.dresscode.domain.design.repository.DesignUsage;
import team.dresscode.domain.design.repository.DressDesign;
import team.dresscode.domain.design.repository.DressDesignRepository;
import team.dresscode.domain.design.repository.ImageGenerationJob;
import team.dresscode.domain.design.repository.ImageGenerationJobRepository;
import team.dresscode.domain.member.repository.UserRepository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "springdoc.api-docs.enabled=true")
class AuthApiTest {
    @MockitoBean GoogleTokenVerifier google;
    @MockitoBean GoogleCodeExchanger codes;
    @Autowired AuthService auth;
    @Autowired JwtEncoder encoder;
    @Autowired UserRepository users;
    @Autowired DressDesignRepository designs;
    @Autowired ImageGenerationJobRepository jobs;
    @LocalServerPort int port;

    private AuthService.Tokens login() {
        stubGoogle("api-" + UUID.randomUUID(), "다운");
        return auth.loginWithGoogle("code", "uri").tokens();
    }

    private void stubGoogle(String subject, String name) {
        when(codes.exchange("code", "uri")).thenReturn("id-token");
        when(google.verify("id-token")).thenReturn(new GoogleUser(subject, name));
    }

    private HttpResponse<String> send(String method, String path, String accessToken, String body) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Content-Type", "application/json")
                .method(method, body == null ? HttpRequest.BodyPublishers.noBody()
                        : HttpRequest.BodyPublishers.ofString(body));
        if (accessToken != null) {
            request.header("Authorization", "Bearer " + accessToken);
        }
        return HttpClient.newHttpClient().send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private static void assertResponse(HttpResponse<String> response, int status, String code) {
        assertThat(response.statusCode()).isEqualTo(status);
        assertThat(response.body()).contains("\"code\":\"" + code + "\"", "\"success\":" + (status < 400));
    }

    /** 빌더 입력과 생성 작업을 남긴다. 상태는 PENDING이다. */
    private ImageGenerationJob job(long userId, DesignUsage usage) {
        var input = designs.save(DressDesign.builderInput(userId, usage, Map.of(), "레이스"));
        return jobs.save(new ImageGenerationJob(userId, input.getId(), UUID.randomUUID().toString()));
    }

    private void succeed(long userId, DesignUsage usage) {
        var job = job(userId, usage);
        var result = designs.save(DressDesign.generated(userId, usage, UUID.randomUUID() + ".png"));
        job.succeed(result.getId());
        jobs.save(job);
    }

    private void assertHasBaseDesign(boolean expected) throws Exception {
        var response = send("POST", "/auth/google", null, "{\"code\":\"code\",\"redirectUri\":\"uri\"}");
        assertResponse(response, 200, "COMMON200");
        assertThat(response.body()).contains("\"hasBaseDesign\":" + expected);
    }

    @Test
    void hasBaseDesignOnlyAfterTheMembersOwnBaseGenerationSucceeds() throws Exception {
        var subject = "api-" + UUID.randomUUID();
        var userId = users.findOrCreate(subject, "다운").id();
        var other = users.findOrCreate("api-" + UUID.randomUUID(), "남").id();
        stubGoogle(subject, "다운");
        succeed(other, DesignUsage.BASE);

        designs.save(DressDesign.builderInput(userId, DesignUsage.BASE, Map.of(), "레이스"));
        assertHasBaseDesign(false);
        var waiting = job(userId, DesignUsage.BASE);
        assertHasBaseDesign(false);
        waiting.start();
        waiting = jobs.save(waiting);
        assertHasBaseDesign(false);
        waiting.fail("INTERRUPTED");
        jobs.save(waiting);
        assertHasBaseDesign(false);
        succeed(userId, DesignUsage.FITTING);
        assertHasBaseDesign(false);
        succeed(userId, DesignUsage.BASE);
        assertHasBaseDesign(true);
        // 다시 만들기가 실패해도 직전 성공본이 남는다.
        var retry = job(userId, DesignUsage.BASE);
        retry.fail("INTERRUPTED");
        jobs.save(retry);
        assertHasBaseDesign(true);
    }

    @Test
    void googleLoginSignsUpOnceThenReusesTheAccount() throws Exception {
        stubGoogle("api-" + UUID.randomUUID(), "가".repeat(25));
        var body = "{\"code\":\"code\",\"redirectUri\":\"uri\"}";
        var first = send("POST", "/auth/google", null, body);
        assertResponse(first, 200, "COMMON200");
        assertThat(first.body()).contains("\"isNewUser\":true", "\"nickname\":\"" + "가".repeat(20) + "\"",
                "\"hasBaseDesign\":false", "\"accessToken\":", "\"refreshToken\":");
        assertThat(send("POST", "/auth/google", null, body).body()).contains("\"isNewUser\":false");
    }

    @Test
    void googleLoginRejectsBadInput() throws Exception {
        when(codes.exchange("used", "uri")).thenThrow(new InvalidTokenException());
        assertResponse(send("POST", "/auth/google", null,
                "{\"code\":\"used\",\"redirectUri\":\"uri\"}"), 400, "AUTH4001");
        assertResponse(send("POST", "/auth/google", null, "{\"code\":\"used\"}"), 400, "COMMON400");
        when(codes.exchange("down", "uri")).thenThrow(new IllegalStateException("google unavailable"));
        assertResponse(send("POST", "/auth/google", null,
                "{\"code\":\"down\",\"redirectUri\":\"uri\"}"), 500, "COMMON500");
    }

    @Test
    void staleAccessTokenDoesNotBlockRefresh() throws Exception {
        var tokens = login();
        assertResponse(send("POST", "/auth/refresh", "stale-token",
                "{\"refreshToken\":\"" + tokens.refreshToken() + "\"}"), 200, "COMMON200");
    }

    @Test
    void refreshAndLogoutFollowTheCommonResponse() throws Exception {
        var first = login();
        var refreshed = send("POST", "/auth/refresh", null,
                "{\"refreshToken\":\"" + first.refreshToken() + "\"}");
        assertResponse(refreshed, 200, "COMMON200");
        assertThat(refreshed.body()).contains("\"accessToken\":", "\"refreshToken\":");

        var subject = "api-" + UUID.randomUUID();
        stubGoogle(subject, "다운");
        var tokens = auth.loginWithGoogle("code", "uri").tokens();
        var otherDevice = auth.loginWithGoogle("code", "uri").tokens();
        var loggedOut = send("POST", "/auth/logout", tokens.accessToken(), null);
        assertResponse(loggedOut, 200, "COMMON200");
        assertThat(loggedOut.body()).contains("\"data\":null");
        assertResponse(send("POST", "/auth/refresh", null,
                "{\"refreshToken\":\"" + tokens.refreshToken() + "\"}"), 401, "AUTH4012");
        // 다른 기기의 세션은 그대로이고, 갱신한 토큰으로 로그아웃해도 그 세션이 끝난다.
        var renewed = auth.refresh(otherDevice.refreshToken());
        assertResponse(send("POST", "/auth/logout", renewed.accessToken(), null), 200, "COMMON200");
        assertResponse(send("POST", "/auth/refresh", null,
                "{\"refreshToken\":\"" + renewed.refreshToken() + "\"}"), 401, "AUTH4012");
    }

    @Test
    void errorsUseTheCommonCodes() throws Exception {
        assertResponse(send("POST", "/auth/refresh", null, "{}"), 400, "COMMON400");
        assertResponse(send("POST", "/auth/refresh", null, "not json"), 400, "COMMON400");
        assertResponse(send("POST", "/auth/logout", null, null), 401, "AUTH401");
        assertResponse(send("POST", "/auth/logout", "not-a-token", null), 401, "AUTH4012");
        assertResponse(send("GET", "/no-such-path", login().accessToken(), null), 404, "COMMON404");

        var past = Instant.now().minusSeconds(3600);
        var claims = JwtClaimsSet.builder().issuer(AccessTokenService.ISSUER).subject("1")
                .issuedAt(past).expiresAt(past.plusSeconds(60)).build();
        var expired = encoder.encode(JwtEncoderParameters.from(
                JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
        assertResponse(send("POST", "/auth/logout", expired, null), 401, "AUTH4011");
    }

    @Test
    void apiDocsIncludeAuthOperations() throws Exception {
        // 문서 경로 접근은 local 프로필에서만 열리므로 로그인한 상태로 읽는다.
        var docs = send("GET", "/v3/api-docs", login().accessToken(), null);
        assertThat(docs.body()).contains("\"/auth/google\"", "\"/auth/refresh\"", "\"/auth/logout\"", "\"bearer\"");
    }
}
