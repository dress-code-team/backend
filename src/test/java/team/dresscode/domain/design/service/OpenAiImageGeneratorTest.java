package team.dresscode.domain.design.service;

import java.net.InetSocketAddress;
import java.time.Duration;
import java.util.Base64;

import com.sun.net.httpserver.HttpServer;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class OpenAiImageGeneratorTest {
    static final String URI = "https://openai.test/v1/images/generations";
    MockRestServiceServer server;
    OpenAiImageGenerator generator;

    @BeforeEach
    void setUp() {
        var builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        generator = new OpenAiImageGenerator(builder, "https://openai.test/v1/", "test-key", "test-model", "1024x1536", "low", "webp", 85);
    }

    @Test
    void sendsPromptAndDecodesImage() {
        var image = Base64.getEncoder().encodeToString(new byte[] {1, 2, 3});
        server.expect(requestTo(URI))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer test-key"))
                .andExpect(jsonPath("$.model").value("test-model"))
                .andExpect(jsonPath("$.prompt").value("a dress"))
                .andExpect(jsonPath("$.size").value("1024x1536"))
                .andExpect(jsonPath("$.quality").value("low"))
                .andExpect(jsonPath("$.output_format").value("webp"))
                .andExpect(jsonPath("$.output_compression").value(85))
                .andExpect(jsonPath("$.n").value(1))
                .andRespond(withSuccess("{\"data\":[{\"b64_json\":\"" + image
                        + "\"}],\"usage\":{\"input_tokens\":70,\"output_tokens\":408}}", MediaType.APPLICATION_JSON));

        var generated = generator.generate("a dress");
        assertThat(generated.content()).containsExactly(1, 2, 3);
        assertThat(generated.extension()).isEqualTo("webp");
        server.verify();
    }

    @Test
    void editSendsBaseImageWithPrompt() {
        server.expect(requestTo("https://openai.test/v1/images/edits"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer test-key"))
                .andExpect(jsonPath("$.model").value("test-model"))
                .andExpect(jsonPath("$.prompt").value("add a bow"))
                .andExpect(jsonPath("$.size").value("1024x1536"))
                .andExpect(jsonPath("$.output_format").value("webp"))
                .andExpect(jsonPath("$.images.length()").value(1))
                .andExpect(jsonPath("$.images[0].image_url").value("data:image/webp;base64,BAUG"))
                .andRespond(withSuccess("{\"data\":[{\"b64_json\":\"AQID\"}]}", MediaType.APPLICATION_JSON));

        var edited = generator.edit(new ImageGenerator.GeneratedImage(new byte[] {4, 5, 6}, "webp"), "add a bow");
        assertThat(edited.content()).containsExactly(1, 2, 3);
        server.verify();
    }

    @Test
    void reportsModerationBlockAsContentRejected() {
        server.expect(requestTo(URI))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST).contentType(MediaType.APPLICATION_JSON)
                        .body("{\"error\":{\"code\":\"moderation_blocked\",\"message\":\"blocked\"}}"));

        assertThatThrownBy(() -> generator.generate("a dress"))
                .isInstanceOfSatisfying(ImageGenerationException.class,
                        e -> assertThat(e.errorCode()).isEqualTo(ImageGenerationException.CONTENT_REJECTED));
    }

    @Test
    void reportsServerErrorAndEmptyResponseAsGenerationFailed() {
        server.expect(requestTo(URI))
                .andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR));
        server.expect(requestTo(URI))
                .andRespond(withSuccess("{\"data\":[]}", MediaType.APPLICATION_JSON));

        for (int i = 0; i < 2; i++) {
            assertThatThrownBy(() -> generator.generate("a dress"))
                    .isInstanceOfSatisfying(ImageGenerationException.class,
                            e -> assertThat(e.errorCode()).isEqualTo(ImageGenerationException.GENERATION_FAILED));
        }
    }

    @Test
    void doesNotCallOpenAiWithoutApiKey() {
        var builder = RestClient.builder();
        var noCalls = MockRestServiceServer.bindTo(builder).build();
        var unconfigured = new OpenAiImageGenerator(builder, "https://openai.test/v1", "", "test-model", "1024x1536", "low", "webp", 85);

        assertThatThrownBy(() -> unconfigured.generate("a dress"))
                .isInstanceOfSatisfying(ImageGenerationException.class,
                        e -> assertThat(e.errorCode()).isEqualTo(ImageGenerationException.NOT_CONFIGURED));
        noCalls.verify();
    }

    /** 실제 HTTP 서버가 늦게 답하면 기다리다 멈추고 실패로 알린다. */
    @Test
    void reportsTimeoutAsGenerationFailed() throws Exception {
        var slow = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        slow.createContext("/v1/images/generations", exchange -> {
            try {
                Thread.sleep(3000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            exchange.close();
        });
        slow.start();
        try {
            var impatient = new OpenAiImageGenerator("http://127.0.0.1:" + slow.getAddress().getPort() + "/v1",
                    Duration.ofMillis(300), "test-key", "test-model", "1024x1536", "low", "webp", 85);
            var started = System.nanoTime();

            assertThatThrownBy(() -> impatient.generate("a dress"))
                    .isInstanceOfSatisfying(ImageGenerationException.class,
                            e -> assertThat(e.errorCode()).isEqualTo(ImageGenerationException.GENERATION_FAILED));
            assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofSeconds(2));
        } finally {
            slow.stop(0);
        }
    }

    @Test
    void doesNotSendCompressionForPng() {
        var builder = RestClient.builder();
        var pngServer = MockRestServiceServer.bindTo(builder).build();
        var png = new OpenAiImageGenerator(builder, "https://openai.test/v1", "test-key", "test-model", "1024x1536",
                "low", "png", 85);
        pngServer.expect(requestTo(URI))
                .andExpect(jsonPath("$.output_format").value("png"))
                .andExpect(jsonPath("$.output_compression").doesNotExist())
                .andRespond(withSuccess("{\"data\":[{\"b64_json\":\"AQID\"}]}", MediaType.APPLICATION_JSON));

        assertThat(png.generate("a dress").extension()).isEqualTo("png");
        pngServer.verify();
    }
}
