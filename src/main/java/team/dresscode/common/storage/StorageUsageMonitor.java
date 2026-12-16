package team.dresscode.common.storage;

import java.util.Locale;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 저장 공간이 거절 기준에 닿았는지 주기적으로 WARN 로그로 남긴다. 헬스 체크에는 연결하지 않는다.
 * 자동 배포는 /actuator/health가 UP이어야 성공으로 보므로, 여유가 모자랄 때 재배포가 막히지 않게 한다.
 *
 * <p>{@code @Scheduled}는 {@code @EnableScheduling}이 있어야 돈다. 이 프로젝트에서 그 선언은
 * {@code team.dresscode.domain.tour.service.FittingFileCleanup}에 있고(12줄), 같은 클래스의
 * {@code @Scheduled}(42줄)도 같은 선언에 기대 있다. 이 클래스는 따로 선언을 두지 않았으므로 그 선언을
 * 지우거나 옮기면 이 점검도 조용히 멈춘다.
 */
@Component
class StorageUsageMonitor {
    private static final Logger log = LoggerFactory.getLogger(StorageUsageMonitor.class);
    private static final double GIB = 1024.0 * 1024 * 1024;

    private final DiskGuard disk;

    StorageUsageMonitor(DiskGuard disk) {
        this.disk = disk;
    }

    @Scheduled(initialDelay = 60_000, fixedDelayString = "${storage.usage-log.interval}")
    void logUsage() {
        var usage = disk.usage();
        if (!usage.known()) {
            return;
        }
        var used = usage.total() > 0 ? 100.0 * (usage.total() - usage.usable()) / usage.total() : 0;
        if (usage.usable() < disk.generationMinFree()) {
            log.warn("저장 공간이 매우 부족합니다. 사진 업로드와 이미지 생성을 모두 거절하고 있습니다. {}",
                    describe(usage, used));
        } else if (usage.usable() < disk.photoMinFree()) {
            log.warn("저장 공간이 부족합니다. 사진 업로드를 거절하고 있습니다. {}", describe(usage, used));
        }
    }

    private String describe(DiskGuard.Usage usage, double usedPercent) {
        return String.format(Locale.ROOT, "여유 %.2fGB / 전체 %.2fGB (사용 %.0f%%), 거절 기준 사진 %.2fGB · 생성 %.2fGB",
                usage.usable() / GIB, usage.total() / GIB, usedPercent,
                disk.photoMinFree() / GIB, disk.generationMinFree() / GIB);
    }
}
