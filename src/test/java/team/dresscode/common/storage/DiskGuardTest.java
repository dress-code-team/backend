package team.dresscode.common.storage;

import java.io.IOException;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.util.unit.DataSize;

import static org.assertj.core.api.Assertions.assertThat;

class DiskGuardTest {
    private static final long MB = 1024L * 1024;
    private static final long GB = 1024 * MB;

    @TempDir Path dir;

    private static DiskGuard.Space free(long usable) {
        return new DiskGuard.Space() {
            @Override
            public long usableBytes() {
                return usable;
            }

            @Override
            public long totalBytes() {
                return 20 * GB;
            }
        };
    }

    private static DiskGuard guard(long usable) {
        return new DiskGuard(free(usable), DataSize.ofGigabytes(2), DataSize.ofGigabytes(1));
    }

    @Test
    void photoNeedsTheMinimumToRemainAfterTheFileIsSaved() {
        var guard = guard(2 * GB + 10 * MB);

        assertThat(guard.hasRoomForPhoto(10 * MB)).isTrue();
        assertThat(guard.hasRoomForPhoto(10 * MB + 1)).isFalse();
    }

    @Test
    void exactlyTheMinimumIsStillAllowedAndOneByteLessIsNot() {
        assertThat(guard(2 * GB).hasRoomForPhoto(0)).isTrue();
        assertThat(guard(2 * GB - 1).hasRoomForPhoto(0)).isFalse();
        assertThat(guard(GB).hasRoomForGeneration()).isTrue();
        assertThat(guard(GB - 1).hasRoomForGeneration()).isFalse();
    }

    @Test
    void generationIsRefusedOnlyBelowTheLowerLine() {
        // 사진은 이미 거절하지만 이미지 생성은 계속 받는다.
        var guard = guard(GB + GB / 2);

        assertThat(guard.hasRoomForPhoto(1)).isFalse();
        assertThat(guard.hasRoomForGeneration()).isTrue();
    }

    @Test
    void unreadableFreeSpaceDoesNotBlockAnything() {
        var unreadable = new DiskGuard(new DiskGuard.Space() {
            @Override
            public long usableBytes() throws IOException {
                throw new IOException("읽을 수 없음");
            }

            @Override
            public long totalBytes() throws IOException {
                throw new IOException("읽을 수 없음");
            }
        }, DataSize.ofGigabytes(2), DataSize.ofGigabytes(1));

        assertThat(unreadable.hasRoomForPhoto(10 * MB)).isTrue();
        assertThat(unreadable.hasRoomForGeneration()).isTrue();
        assertThat(unreadable.usage().known()).isFalse();
    }

    @Test
    void zeroMinimumsOnlyRequireRoomForTheFileItself() {
        var guard = new DiskGuard(free(5 * MB), DataSize.ofBytes(0), DataSize.ofBytes(0));

        assertThat(guard.hasRoomForPhoto(5 * MB)).isTrue();
        assertThat(guard.hasRoomForPhoto(5 * MB + 1)).isFalse();
        assertThat(guard.hasRoomForGeneration()).isTrue();
    }

    @Test
    void readsTheVolumeOfTheNearestExistingFolderWhenTheStorageFolderIsNotCreatedYet() {
        var guard = new DiskGuard(dir.resolve("not/created/yet").toString(), DataSize.ofBytes(0), DataSize.ofBytes(0));

        var usage = guard.usage();

        assertThat(usage.known()).isTrue();
        assertThat(usage.total()).isPositive();
        assertThat(usage.usable()).isBetween(0L, usage.total());
    }

    @Test
    void anUnreachableMinimumRefusesOnTheRealDisk() {
        var guard = new DiskGuard(dir.toString(), DataSize.ofTerabytes(100), DataSize.ofTerabytes(100));

        assertThat(guard.hasRoomForPhoto(1)).isFalse();
        assertThat(guard.hasRoomForGeneration()).isFalse();
    }
}
