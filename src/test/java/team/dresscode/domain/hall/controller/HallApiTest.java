package team.dresscode.domain.hall.controller;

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

import team.dresscode.domain.auth.service.AuthService;
import team.dresscode.domain.auth.service.GoogleCodeExchanger;
import team.dresscode.domain.auth.service.GoogleTokenVerifier;
import team.dresscode.domain.auth.service.GoogleUser;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "springdoc.api-docs.enabled=true")
class HallApiTest {
    @MockitoBean GoogleTokenVerifier google;
    @MockitoBean GoogleCodeExchanger codes;
    @Autowired AuthService auth;
    @Autowired JdbcTemplate db;
    @LocalServerPort int port;

    private record Member(long userId, String token) {}

    private Member signUp() {
        var subject = "hall-" + UUID.randomUUID();
        when(codes.exchange("code", "uri")).thenReturn("id-token");
        when(google.verify("id-token")).thenReturn(new GoogleUser(subject, "다운"));
        var login = auth.loginWithGoogle("code", "uri");
        return new Member(login.user().id(), login.tokens().accessToken());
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

    private HttpResponse<String> put(Member member, String body) throws Exception {
        return send("PUT", "/me/hall", member.token(), body);
    }

    private String get(Member member) throws Exception {
        var response = send("GET", "/me/hall", member.token(), null);
        assertThat(response.statusCode()).isEqualTo(200);
        return response.body();
    }

    @Test
    void memberWithoutHallGetsNullData() throws Exception {
        assertThat(get(signUp())).contains("\"code\":\"COMMON200\"", "\"data\":null");
    }

    @Test
    void savesOneHallPerMemberAndOverwritesIt() throws Exception {
        var member = signUp();
        var other = signUp();

        var first = put(member, "{\"mood\":\"BRIGHT\",\"size\":\"MEDIUM\",\"name\":\"  더 채플  \"}");
        assertThat(first.statusCode()).isEqualTo(200);
        assertThat(first.body()).contains("\"message\":\"웨딩홀을 저장했습니다.\"",
                "\"hallId\":" + member.userId(), "\"name\":\"더 채플\"");

        assertThat(put(member, "{\"mood\":\"DARK\",\"size\":\"LARGE\"}").statusCode()).isEqualTo(200);
        assertThat(get(member)).contains("\"hallId\":" + member.userId(), "\"mood\":\"DARK\"",
                "\"size\":\"LARGE\"", "\"name\":null");
        assertThat(db.queryForObject("SELECT COUNT(*) FROM user_halls WHERE user_id = ?", Integer.class,
                member.userId())).isEqualTo(1);
        assertThat(get(other)).contains("\"data\":null");
    }

    @Test
    void nameIsOptionalAndLimitedToHundredCharacters() throws Exception {
        var member = signUp();
        var body = "{\"mood\":\"OUTDOOR\",\"size\":\"SMALL\",\"name\":\"%s\"}";
        assertThat(put(member, body.formatted("   ")).body()).contains("\"name\":null");
        assertThat(put(member, body.formatted("🌸".repeat(100))).statusCode()).isEqualTo(200);
        var tooLong = put(member, body.formatted("가".repeat(101)));
        assertThat(tooLong.statusCode()).isEqualTo(400);
        assertThat(tooLong.body()).contains("\"message\":\"웨딩홀 이름은 100자 이내로 입력해 주세요.\"");
        assertThat(get(member)).contains("\"name\":\"" + "🌸".repeat(100) + "\"");
    }

    @Test
    void rejectsMissingOrUnknownValues() throws Exception {
        var member = signUp();
        for (var body : new String[] {
                "{}",
                "{\"size\":\"SMALL\"}",
                "{\"mood\":\"BRIGHT\"}",
                "{\"mood\":null,\"size\":\"SMALL\"}",
                "{\"mood\":\"bright\",\"size\":\"SMALL\"}",
                "{\"mood\":\"BRIGHT\",\"size\":\"HUGE\"}",
                "{\"mood\":0,\"size\":1}",
                "not json"}) {
            var response = put(member, body);
            assertThat(response.statusCode()).as(body).isEqualTo(400);
            assertThat(response.body()).as(body).contains("\"code\":\"COMMON400\"", "\"data\":null");
        }
        assertThat(get(member)).contains("\"data\":null");
    }

    @Test
    void invalidValuesAreExplainedInKorean() throws Exception {
        var member = signUp();
        assertThat(put(member, "{\"size\":\"SMALL\"}").body()).contains("분위기를 선택해 주세요.");
        assertThat(put(member, "{\"mood\":\"bright\",\"size\":\"SMALL\"}").body())
                .contains("분위기는 BRIGHT, DARK, OUTDOOR 중 하나여야 합니다.");
        assertThat(put(member, "{\"mood\":\"BRIGHT\"}").body()).contains("크기를 선택해 주세요.");
        assertThat(put(member, "{\"mood\":\"BRIGHT\",\"size\":\"HUGE\"}").body())
                .contains("크기는 SMALL, MEDIUM, LARGE 중 하나여야 합니다.");
    }

    @Test
    void requiresLogin() throws Exception {
        for (var method : new String[] {"GET", "PUT"}) {
            var response = send(method, "/me/hall", null,
                    method.equals("PUT") ? "{\"mood\":\"BRIGHT\",\"size\":\"SMALL\"}" : null);
            assertThat(response.statusCode()).isEqualTo(401);
            assertThat(response.body()).contains("\"code\":\"AUTH401\"");
        }
    }

    @Test
    void hallIsRemovedWithItsMember() throws Exception {
        var member = signUp();
        assertThat(put(member, "{\"mood\":\"BRIGHT\",\"size\":\"SMALL\"}").statusCode()).isEqualTo(200);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM user_halls WHERE user_id = ?", Integer.class,
                member.userId())).isEqualTo(1);
        db.update("DELETE FROM users WHERE user_id = ?", member.userId());
        assertThat(db.queryForObject("SELECT COUNT(*) FROM user_halls WHERE user_id = ?", Integer.class,
                member.userId())).isZero();
    }

    @Test
    void apiDocsIncludeHallOperations() throws Exception {
        var docs = send("GET", "/v3/api-docs", signUp().token(), null);
        assertThat(docs.body()).contains("\"/me/hall\"", "OUTDOOR", "LARGE");
    }
}
