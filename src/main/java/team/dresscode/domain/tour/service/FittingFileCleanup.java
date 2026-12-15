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

    /**
     * 저장은 했지만 어디에도 기록하지 못한 파일을 바로 지우고, 지우지 못하면 대기열에 넣어 나중에 다시 지운다.
     * 업로드·생성 결과처럼 DB 트랜잭션이 끝난 뒤에 부른다. 예외는 던지지 않아 호출한 쪽의 흐름을 바꾸지 않는다.
     */
    public void deleteOrEnqueue(String key) {
        try {
            if (storage.tryDelete(key)) {
                return;
            }
        } catch (RuntimeException e) {
            log.warn("파일을 지우지 못해 대기열에 넣습니다 key={}", key, e);
        }
        try {
            tasks.enqueueInNewTransaction(key);
        } catch (RuntimeException e) {
            log.error("지우지 못한 파일을 대기열에도 넣지 못했습니다 key={}", key, e);
        }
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
