package team.dresscode.common.storage;

import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LocalImageStorageTest {
    @TempDir Path dir;

    @Test
    void savesFileAndBuildsUrl() throws Exception {
        var storage = new LocalImageStorage(dir.toString(), "http://localhost:8080/");

        var key = storage.save("designs", "png", new byte[] {1, 2, 3});

        assertThat(key).matches("designs/[0-9a-f-]{36}\\.png");
        assertThat(Files.readAllBytes(dir.resolve(key))).containsExactly(1, 2, 3);
        assertThat(storage.urlOf(key)).isEqualTo("http://localhost:8080/files/" + key);
        assertThat(storage.urlOf(null)).isNull();
        assertThat(storage.tryDelete("designs/../" + key)).isFalse();
        assertThat(storage.tryDelete(key)).isTrue();
        assertThat(dir.resolve(key)).doesNotExist();
        assertThat(storage.tryDelete(key)).isTrue();
    }

    @Test
    void aWriteFailureStaysAnUncheckedIOException() throws Exception {
        // 저장 폴더 자리에 일반 파일이 있어 폴더를 만들 수 없다. 쓰기 실패는 문구를 가리지 않고 기존처럼 그대로 던진다.
        var notAFolder = Files.createFile(dir.resolve("not-a-folder"));
        var storage = new LocalImageStorage(notAFolder.toString(), "http://localhost:8080");

        assertThatThrownBy(() -> storage.save("designs", "png", new byte[] {1}))
                .isInstanceOf(UncheckedIOException.class);
    }

    @Test
    void refusesFolderOutsideRoot() {
        var storage = new LocalImageStorage(dir.toString(), "http://localhost:8080");

        assertThatThrownBy(() -> storage.save("../outside", "png", new byte[] {1}))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
