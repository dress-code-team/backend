package team.dresscode.common.storage;

import java.util.List;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.util.unit.DataSize;

import static org.assertj.core.api.Assertions.assertThat;

class StorageUsageMonitorTest {
    private static final long GB = 1024L * 1024 * 1024;

    private final ListAppender<ILoggingEvent> logs = new ListAppender<>();
    private final Logger logger = (Logger) LoggerFactory.getLogger(StorageUsageMonitor.class);

    @BeforeEach
    void capture() {
        logs.start();
        logger.addAppender(logs);
    }

    @AfterEach
    void release() {
        logger.detachAppender(logs);
    }

    private static StorageUsageMonitor monitor(long usable) {
        var space = new DiskGuard.Space() {
            @Override
            public long usableBytes() {
                return usable;
            }

            @Override
            public long totalBytes() {
                return 20 * GB;
            }
        };
        return new StorageUsageMonitor(new DiskGuard(space, DataSize.ofGigabytes(2), DataSize.ofGigabytes(1)));
    }

    private List<ILoggingEvent> warnings() {
        return logs.list.stream().filter(event -> event.getLevel() == Level.WARN).toList();
    }

    @Test
    void staysQuietWhileThereIsRoomForPhotos() {
        monitor(10 * GB).logUsage();
        monitor(2 * GB).logUsage();

        assertThat(logs.list).isEmpty();
    }

    @Test
    void warnsWhilePhotoUploadsAreRefused() {
        monitor(GB + GB / 2).logUsage();

        assertThat(warnings()).hasSize(1);
        var message = warnings().getFirst().getFormattedMessage();
        assertThat(message).contains("사진 업로드를 거절", "여유 1.50GB / 전체 20.00GB (사용 93%)", "사진 2.00GB · 생성 1.00GB");
        assertThat(message).doesNotContain("이미지 생성을 모두");
    }

    @Test
    void warnsStrongerWhileImageGenerationIsRefusedToo() {
        monitor(GB / 2).logUsage();

        assertThat(warnings()).hasSize(1);
        assertThat(warnings().getFirst().getFormattedMessage()).contains("사진 업로드와 이미지 생성을 모두 거절");
    }

    @Test
    void doesNotReportWhenTheFreeSpaceCannotBeRead() {
        var unreadable = new DiskGuard(new DiskGuard.Space() {
            @Override
            public long usableBytes() throws java.io.IOException {
                throw new java.io.IOException("읽을 수 없음");
            }

            @Override
            public long totalBytes() throws java.io.IOException {
                throw new java.io.IOException("읽을 수 없음");
            }
        }, DataSize.ofGigabytes(2), DataSize.ofGigabytes(1));

        new StorageUsageMonitor(unreadable).logUsage();

        assertThat(logs.list).isEmpty();
    }
}
