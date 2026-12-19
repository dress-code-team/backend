package team.dresscode.domain.design.service;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.annotation.JsonProperty;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import static team.dresscode.domain.design.service.ImageGenerationException.CONTENT_REJECTED;
import static team.dresscode.domain.design.service.ImageGenerationException.GENERATION_FAILED;
import static team.dresscode.domain.design.service.ImageGenerationException.NOT_CONFIGURED;

/** OpenAI 이미지 생성 API를 호출한다. API 키는 환경 변수 OPENAI_API_KEY로만 받는다. */
@Component
class OpenAiImageGenerator implements ImageGenerator {
    private static final Logger log = LoggerFactory.getLogger(OpenAiImageGenerator.class);

    record Image(@JsonProperty("b64_json") String b64Json) {
    }

    /** 비용은 토큰 수로 정해진다. 응답에 없으면 null이다. */
    record Usage(@JsonProperty("input_tokens") Long inputTokens, @JsonProperty("output_tokens") Long outputTokens) {
    }

    record Generated(List<Image> data, Usage usage) {
    }

    record ErrorBody(Detail error) {
        record Detail(String code) {
        }
    }

    private final RestClient client;
    private final String uri;
    private final String editUri;
    private final String apiKey;
    private final String model;
    private final String size;
    private final String quality;
    private final String outputFormat;
    private final int outputCompression;

    @Autowired
    OpenAiImageGenerator(
            @Value("${image-generation.openai.base-url}") String baseUrl,
            @Value("${image-generation.openai.timeout}") Duration timeout,
            @Value("${image-generation.openai.api-key}") String apiKey,
            @Value("${image-generation.openai.model}") String model,
            @Value("${image-generation.openai.size}") String size,
            @Value("${image-generation.openai.quality}") String quality,
            @Value("${image-generation.openai.output-format}") String outputFormat,
            @Value("${image-generation.openai.output-compression}") int outputCompression) {
        this(RestClient.builder().requestFactory(requestFactory(timeout)), baseUrl, apiKey, model, size, quality,
                outputFormat, outputCompression);
    }

    OpenAiImageGenerator(RestClient.Builder builder, String baseUrl, String apiKey, String model, String size,
            String quality, String outputFormat, int outputCompression) {
        this.client = builder.build();
        this.uri = baseUrl.replaceAll("/+$", "") + "/images/generations";
        this.editUri = baseUrl.replaceAll("/+$", "") + "/images/edits";
        this.apiKey = apiKey;
        this.model = model;
        this.size = size;
        this.quality = quality;
        this.outputFormat = outputFormat;
        this.outputCompression = outputCompression;
    }

    /** 응답을 timeout 안에 받지 못하면 실패로 처리한다. 공식 문서 기준으로 복잡한 프롬프트는 2분까지 걸릴 수 있다. */
    private static JdkClientHttpRequestFactory requestFactory(Duration timeout) {
        var factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build());
        factory.setReadTimeout(timeout);
        return factory;
    }

    @Override
    public GeneratedImage generate(String prompt) {
        return call(uri, requestBody(prompt));
    }

    /** 바탕 그림은 data URL로 함께 보낸다. */
    @Override
    public GeneratedImage edit(GeneratedImage base, String prompt) {
        var body = requestBody(prompt);
        var type = "jpg".equals(base.extension()) ? "jpeg" : base.extension();
        body.put("images", List.of(Map.of("image_url",
                "data:image/" + type + ";base64," + Base64.getEncoder().encodeToString(base.content()))));
        return call(editUri, body);
    }

    private GeneratedImage call(String uri, Map<String, Object> body) {
        if (apiKey.isBlank()) {
            throw new ImageGenerationException(NOT_CONFIGURED, "OPENAI_API_KEY is not set", null);
        }
        try {
            var generated = client.post().uri(uri)
                    .header("Authorization", "Bearer " + apiKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(Generated.class);
            if (generated == null || generated.data() == null || generated.data().isEmpty()
                    || generated.data().get(0).b64Json() == null) {
                throw new ImageGenerationException(GENERATION_FAILED, "OpenAI response has no image", null);
            }
            if (generated.usage() != null) {
                log.info("이미지 생성 사용량 model={} quality={} inputTokens={} outputTokens={}",
                        model, quality, generated.usage().inputTokens(), generated.usage().outputTokens());
            }
            return new GeneratedImage(Base64.getDecoder().decode(generated.data().get(0).b64Json()), outputFormat);
        } catch (RestClientResponseException e) {
            // 응답 본문에는 프롬프트가 들어 있을 수 있어 상태 코드만 남긴다.
            var rejected = "moderation_blocked".equals(errorCode(e));
            throw new ImageGenerationException(rejected ? CONTENT_REJECTED : GENERATION_FAILED,
                    "OpenAI responded with HTTP " + e.getStatusCode().value(), e);
        } catch (RestClientException | IllegalArgumentException e) {
            throw new ImageGenerationException(GENERATION_FAILED, "OpenAI call failed", e);
        }
    }

    /** PNG는 압축률을 받지 않는다. WebP와 JPEG는 압축해서 파일 크기를 줄인다. */
    private Map<String, Object> requestBody(String prompt) {
        var body = new LinkedHashMap<String, Object>(Map.of("model", model, "prompt", prompt, "size", size,
                "quality", quality, "n", 1, "output_format", outputFormat));
        if (!"png".equals(outputFormat)) {
            body.put("output_compression", outputCompression);
        }
        return body;
    }

    private static String errorCode(RestClientResponseException e) {
        try {
            var body = e.getResponseBodyAs(ErrorBody.class);
            return body == null || body.error() == null ? null : body.error().code();
        } catch (RuntimeException unreadable) {
            return null;
        }
    }
}
