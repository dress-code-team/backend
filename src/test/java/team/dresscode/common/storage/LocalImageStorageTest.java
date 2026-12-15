package team.dresscode.common.storage;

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
    void refusesFolderOutsideRoot() {
        var storage = new LocalImageStorage(dir.toString(), "http://localhost:8080");

        assertThatThrownBy(() -> storage.save("../outside", "png", new byte[] {1}))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
