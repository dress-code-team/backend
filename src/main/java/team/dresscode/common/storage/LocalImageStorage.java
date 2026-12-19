package team.dresscode.common.storage;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.CacheControl;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** 서버 로컬 폴더에 저장하고 생성 이미지만 /files/designs/** 주소로 내준다. 파일 이름은 추측할 수 없는 값으로 만든다. */
@Configuration
class LocalImageStorage implements ImageStorage, WebMvcConfigurer {
    static final String URL_PREFIX = "/files/";
    private static final Logger log = LoggerFactory.getLogger(LocalImageStorage.class);

    private final Path root;
    private final String publicBaseUrl;

    LocalImageStorage(@Value("${storage.local.dir}") String dir,
            @Value("${storage.public-base-url}") String publicBaseUrl) {
        this.root = Path.of(dir).toAbsolutePath().normalize();
        this.publicBaseUrl = publicBaseUrl.replaceAll("/+$", "");
    }

    @Override
    public String save(String folder, String extension, byte[] content) {
        var key = folder + "/" + UUID.randomUUID() + "." + extension;
        var file = root.resolve(key).normalize();
        if (!file.startsWith(root)) {
            throw new IllegalArgumentException("invalid storage folder");
        }
        try {
            Files.createDirectories(file.getParent());
            Files.write(file, content);
        } catch (IOException e) {
            // 쓰다 만 파일은 아무도 가리키지 않으므로 남기지 않는다. 디스크가 찬 상태에서 더 쌓이지 않게 한다.
            try {
                Files.deleteIfExists(file);
            } catch (IOException ignored) {
                log.warn("쓰다 만 파일을 지우지 못했습니다 key={}", key);
            }
            throw new UncheckedIOException(e);
        }
        return key;
    }

    @Override
    public Optional<Resource> readPhoto(String key) {
        var file = root.resolve(key).normalize();
        if (!file.startsWith(root.resolve("fittings")) || !Files.isRegularFile(file)) {
            return Optional.empty();
        }
        return Optional.of(new FileSystemResource(file));
    }

    @Override
    public Optional<byte[]> readDesign(String key) {
        var file = root.resolve(key).normalize();
        if (!file.startsWith(root.resolve("designs")) || !Files.isRegularFile(file)) {
            return Optional.empty();
        }
        try {
            return Optional.of(Files.readAllBytes(file));
        } catch (IOException e) {
            log.warn("디자인 이미지를 읽지 못했습니다 key={}", key, e);
            return Optional.empty();
        }
    }

    @Override
    public void delete(String key) {
        tryDelete(key);
    }

    @Override
    public boolean tryDelete(String key) {
        var file = root.resolve(key).normalize();
        if (!file.startsWith(root) || file.equals(root)
                || !root.relativize(file).toString().replace('\\', '/').equals(key)) {
            return false;
        }
        try {
            Files.deleteIfExists(file);
            return true;
        } catch (IOException e) {
            log.warn("이미지 파일을 지우지 못했습니다 key={}", key, e);
            return false;
        }
    }

    @Override
    public String urlOf(String key) {
        return key == null ? null : publicBaseUrl + URL_PREFIX + key;
    }

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        // 파일 이름이 매번 새로 만들어져 내용이 바뀌지 않으므로 브라우저가 오래 보관해도 된다.
        String designs = root.resolve("designs").toUri().toString();
        registry.addResourceHandler(URL_PREFIX + "designs/**")
                .addResourceLocations(designs.endsWith("/") ? designs : designs + "/")
                .setCacheControl(CacheControl.maxAge(Duration.ofDays(365)).cachePublic().immutable());
    }
}
