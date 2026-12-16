package team.dresscode.common.storage;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.util.unit.DataSize;

/**
 * 저장 폴더의 여유 공간을 보고 새 파일을 받아도 되는지 알려준다.
 * 사진과 생성 이미지가 같은 볼륨을 쓰므로, 사진은 더 높은 선에서 먼저 막고 이미지 생성은 더 낮은 선에서만 막는다.
 * 여유 공간을 읽지 못하면 막지 않는다. 읽는 데 실패했다는 이유로 업로드를 막지 않고, 쓰기 실패는 따로 처리한다.
 *
 * <p>이 확인은 예약이나 락이 없는 사전 확인(advisory)이다. 확인과 쓰기 사이에 다른 요청이 공간을 쓸 수 있고,
 * 그 경우 쓰기에서 {@code IOException}이 나면 기존처럼 500이 된다. 쓰다 만 파일은 {@code LocalImageStorage}가 지운다.
 */
@Component
public class DiskGuard {
    private static final Logger log = LoggerFactory.getLogger(DiskGuard.class);
    private static final long UNKNOWN = -1;

    /** 여유 공간을 읽는 방법. 테스트에서 바꿔 끼운다. */
    interface Space {
        long usableBytes() throws IOException;

        long totalBytes() throws IOException;
    }

    /** 여유 공간과 전체 크기. 읽지 못하면 usable이 -1이다. */
    public record Usage(long usable, long total) {
        public boolean known() {
            return usable != UNKNOWN;
        }
    }

    private final Space space;
    private final long photoMinFree;
    private final long generationMinFree;

    @Autowired
    DiskGuard(@Value("${storage.local.dir}") String dir, @Value("${storage.min-free.photo}") DataSize photoMinFree,
            @Value("${storage.min-free.generation}") DataSize generationMinFree) {
        this(new LocalSpace(Path.of(dir).toAbsolutePath().normalize()), photoMinFree, generationMinFree);
    }

    DiskGuard(Space space, DataSize photoMinFree, DataSize generationMinFree) {
        this.space = space;
        this.photoMinFree = photoMinFree.toBytes();
        this.generationMinFree = generationMinFree.toBytes();
    }

    /** 이 크기의 사진을 저장한 뒤에도 사진용 여유 공간이 남는가. */
    public boolean hasRoomForPhoto(long bytes) {
        var usage = usage();
        if (!usage.known() || usage.usable() - bytes >= photoMinFree) {
            return true;
        }
        log.warn("저장 공간이 부족해 사진 업로드를 거절합니다. 여유 {} 바이트, 사진 {} 바이트, 최소 여유 {} 바이트",
                usage.usable(), bytes, photoMinFree);
        return false;
    }

    /** 이미지 생성을 시작해도 되는가. 사진보다 낮은 선에서만 거절한다. */
    public boolean hasRoomForGeneration() {
        var usage = usage();
        if (!usage.known() || usage.usable() >= generationMinFree) {
            return true;
        }
        log.warn("저장 공간이 부족해 이미지 생성을 거절합니다. 여유 {} 바이트, 최소 여유 {} 바이트",
                usage.usable(), generationMinFree);
        return false;
    }

    public Usage usage() {
        try {
            return new Usage(space.usableBytes(), space.totalBytes());
        } catch (IOException | RuntimeException e) {
            log.warn("저장 공간의 여유를 읽지 못했습니다. 확인 없이 진행합니다.", e);
            return new Usage(UNKNOWN, UNKNOWN);
        }
    }

    public long photoMinFree() {
        return photoMinFree;
    }

    public long generationMinFree() {
        return generationMinFree;
    }

    /** 저장 폴더가 올라가 있는 파일 시스템(볼륨)의 여유 공간. 폴더는 처음 저장할 때 만들어지므로 있는 상위 폴더를 쓴다. */
    private record LocalSpace(Path root) implements Space {
        @Override
        public long usableBytes() throws IOException {
            return Files.getFileStore(existing()).getUsableSpace();
        }

        @Override
        public long totalBytes() throws IOException {
            return Files.getFileStore(existing()).getTotalSpace();
        }

        private Path existing() {
            var path = root;
            while (path != null && !Files.exists(path)) {
                path = path.getParent();
            }
            return path == null ? root : path;
        }
    }
}
