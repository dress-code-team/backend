package team.dresscode.domain.tour.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import team.dresscode.common.storage.ImageStorage;
import team.dresscode.domain.tour.repository.FittingCleanupRepository;

@Service
@EnableScheduling
public class FittingFileCleanup {
    private static final Logger log = LoggerFactory.getLogger(FittingFileCleanup.class);
    private final FittingCleanupRepository tasks;
    private final ImageStorage storage;

    public FittingFileCleanup(FittingCleanupRepository tasks, ImageStorage storage) {
        this.tasks = tasks;
        this.storage = storage;
    }

    @Scheduled(fixedDelay = 30000, initialDelay = 30000)
    public void runBatch() {
        for (var task : tasks.due()) {
            try {
                if (tasks.stillReferenced(task.key()) || storage.tryDelete(task.key())) {
                    tasks.complete(task.id());
                } else {
                    tasks.retry(task.id());
                }
            } catch (RuntimeException e) {
                log.warn("피팅 파일 정리 재시도 예정 id={}", task.id(), e);
                tasks.retry(task.id());
            }
        }
    }
}
