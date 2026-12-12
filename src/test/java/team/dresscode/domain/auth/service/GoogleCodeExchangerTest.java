package team.dresscode.domain.auth.service;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class GoogleCodeExchangerTest {
    private final RestClient.Builder builder = RestClient.builder();
    private final MockRestServiceServer google = MockRestServiceServer.bindTo(builder).build();
    private final GoogleCodeExchanger exchanger = new RestGoogleCodeExchanger(builder, "id", "secret");

    @Test
    void sendsAuthorizationCodeGrantAndReturnsIdToken() {
        var form = new LinkedMultiValueMap<String, String>();
        form.add("code", "the-code");
        form.add("client_id", "id");
        form.add("client_secret", "secret");
        form.add("redirect_uri", "http://localhost:5173/login/callback");
        form.add("grant_type", "authorization_code");
        google.expect(requestTo(RestGoogleCodeExchanger.TOKEN_URI))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().formData(form))
                .andRespond(withSuccess("{\"id_token\":\"jwt\",\"access_token\":\"unused\"}",
                        MediaType.APPLICATION_JSON));

        assertThat(exchanger.exchange("the-code", "http://localhost:5173/login/callback")).isEqualTo("jwt");
        google.verify();
    }

    @Test
    void onlyUserCausedErrorsBecomeInvalidToken() {
        fails(HttpStatus.BAD_REQUEST, "invalid_grant", InvalidTokenException.class);
        fails(HttpStatus.BAD_REQUEST, "redirect_uri_mismatch", InvalidTokenException.class);
        fails(HttpStatus.UNAUTHORIZED, "invalid_client", HttpClientErrorException.class);
        fails(HttpStatus.SERVICE_UNAVAILABLE, "temporarily_unavailable", HttpServerErrorException.class);
    }

    private void fails(HttpStatus status, String error, Class<? extends Exception> expected) {
        google.reset();
        google.expect(requestTo(RestGoogleCodeExchanger.TOKEN_URI)).andRespond(withStatus(status)
                .contentType(MediaType.APPLICATION_JSON).body("{\"error\":\"" + error + "\"}"));
        assertThatThrownBy(() -> exchanger.exchange("c", "u")).isInstanceOf(expected);
    }
}
