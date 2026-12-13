package team.dresscode.domain.design.service;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 실제 OpenAI를 한 번 호출해 이미지를 확인한다. 비용이 들기 때문에 평소 빌드와 CI에서는 돌지 않는다.
 * 실행: OPENAI_LIVE_TEST=true OPENAI_API_KEY=... ./gradlew test --tests '*OpenAiImageGeneratorLiveTest'
 * 결과 이미지는 build/live-image.webp에 저장된다.
 */
@EnabledIfEnvironmentVariable(named = "OPENAI_LIVE_TEST", matches = "true")
class OpenAiImageGeneratorLiveTest {
    @Test
    void generatesDressImage() throws Exception {
        var generator = new OpenAiImageGenerator(RestClient.builder(), "https://api.openai.com/v1", System.getenv("OPENAI_API_KEY"),
                env("OPENAI_IMAGE_MODEL", "gpt-image-2.5-flare"), env("OPENAI_IMAGE_SIZE", "1024x1536"),
                env("OPENAI_IMAGE_QUALITY", "low"), env("OPENAI_IMAGE_FORMAT", "webp"), 85);
        var prompt = new DressPromptBuilder().build(List.of(
                new StyleTag(11L, "SILHOUETTE", "A_LINE", "A라인"),
                new StyleTag(23L, "MATERIAL", "LACE", "레이스"),
                new StyleTag(41L, "SHOULDER", "OFF_SHOULDER", "오프숄더")), null);

        var image = generator.generate(prompt);

        assertThat(image.content().length).isGreaterThan(10_000);
        Files.write(Path.of("build/live-image." + image.extension()), image.content());
    }

    private static String env(String name, String fallback) {
        var value = System.getenv(name);
        return value == null || value.isBlank() ? fallback : value;
    }
}
