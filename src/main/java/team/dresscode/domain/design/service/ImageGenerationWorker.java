package team.dresscode.domain.design.service;

import java.util.List;
import java.util.Objects;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import team.dresscode.common.storage.DiskGuard;
import team.dresscode.common.storage.ImageStorage;
import team.dresscode.domain.design.repository.DressDesign;
import team.dresscode.domain.design.repository.DressDesignRepository;
import team.dresscode.domain.design.repository.ImageGenerationJobRepository;
import team.dresscode.domain.design.repository.JobStatus;
import team.dresscode.domain.member.service.MemberLock;
import team.dresscode.domain.tour.service.FittingFileCleanup;

/**
 * 접수된 작업을 뒤에서 처리한다.
 * 이미지 생성은 오래 걸리므로 그동안 DB 트랜잭션을 잡지 않는다.
 */
@Component
public class ImageGenerationWorker implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(ImageGenerationWorker.class);
    private static final String FOLDER = "designs";
    private static final int FAIL_ATTEMPTS = 3;

    /** baseKey가 있으면 그 그림을 바탕으로 고친다. */
    private record Started(long userId, String prompt, String editPrompt, String baseKey) {
    }

    private final ImageGenerationJobRepository jobs;
    private final DressDesignRepository designs;
    private final StyleTagReader styleTags;
    private final DressPromptBuilder prompts;
    private final ImageGenerator generator;
    private final ImageStorage storage;
    private final TransactionTemplate transaction;
    private final MemberLock members;
    private final FittingFileCleanup cleanup;
    private final DiskGuard disk;

    ImageGenerationWorker(ImageGenerationJobRepository jobs, DressDesignRepository designs, StyleTagReader styleTags,
            DressPromptBuilder prompts, ImageGenerator generator, ImageStorage storage, TransactionTemplate transaction,
            MemberLock members, FittingFileCleanup cleanup, DiskGuard disk) {
        this.disk = disk;
        this.jobs = jobs;
        this.designs = designs;
        this.styleTags = styleTags;
        this.prompts = prompts;
        this.generator = generator;
        this.storage = storage;
        this.transaction = transaction;
        this.members = members;
        this.cleanup = cleanup;
    }

    public void process(Long jobId) {
        try {
            var started = transaction.execute(status -> start(jobId));
            if (started == null) {
                return;
            }
            // 저장할 공간이 없으면 비용이 드는 생성 호출을 하지 않는다. 사진보다 낮은 선에서만 막는다.
            if (!disk.hasRoomForGeneration()) {
                throw new ImageGenerationException(ImageGenerationException.GENERATION_FAILED,
                        "저장 공간이 부족해 이미지를 만들지 않습니다.", null);
            }
            var image = draw(started);
            var imageKey = storage.save(FOLDER, image.extension(), image.content());
            var recorded = false;
            try {
                recorded = Boolean.TRUE.equals(transaction.execute(status -> succeed(started.userId(), jobId, imageKey)));
            } finally {
                // 결과를 남기지 못했으면 아무도 가리키지 않는 파일이 되므로 지운다. 못 지우면 대기열에 남긴다.
                if (!recorded) {
                    cleanup.deleteOrEnqueue(imageKey);
                }
            }
        } catch (ImageGenerationException e) {
            log.warn("이미지 생성 실패 jobId={} errorCode={} ({})", jobId, e.errorCode(), e.getMessage());
            fail(jobId, e.errorCode());
        } catch (RuntimeException e) {
            log.error("이미지 생성 처리 중 오류 jobId={}", jobId, e);
            fail(jobId, ImageGenerationException.GENERATION_FAILED);
        }
    }

    /** 바탕 그림 파일을 읽지 못하면 새로 그린다. */
    private ImageGenerator.GeneratedImage draw(Started started) {
        var base = started.baseKey() == null ? null : storage.readDesign(started.baseKey()).orElse(null);
        if (base == null) {
            return generator.generate(started.prompt());
        }
        var extension = started.baseKey().substring(started.baseKey().lastIndexOf('.') + 1);
        return generator.edit(new ImageGenerator.GeneratedImage(base, extension), started.editPrompt());
    }

    /** 대기 중인 작업만 시작한다. 시작하지 않았으면 null을 돌려준다. */
    private Started start(Long jobId) {
        var job = jobs.findById(jobId).orElse(null);
        if (job == null || job.getStatus() != JobStatus.PENDING) {
            return null;
        }
        var input = designs.findById(job.getInputDesignId()).orElseThrow();
        List<StyleTag> tags = input.getTagIdsByCategory().values().stream()
                .map(tagId -> styleTags.findById(tagId).orElse(null))
                .filter(Objects::nonNull)
                .toList();
        job.start();
        var text = input.getFreeText();
        // 고칠 내용을 적지 않았으면 바탕 그림이 있어도 새로 그린다. 같은 그림이 다시 나오지 않게 한다.
        var base = job.getBaseDesignId() == null || text == null || text.isBlank() ? null
                : designs.findById(job.getBaseDesignId()).orElse(null);
        return new Started(job.getUserId(), prompts.build(tags, text),
                base == null ? null : prompts.buildEdit(text), base == null ? null : base.getImageKey());
    }

    /**
     * 결과 디자인을 만들고 작업을 성공으로 바꾸는 일을 한 번에 한다.
     * 그 사이 회원이 탈퇴했거나 작업이 지워졌거나 이미 실패로 끝났으면 아무것도 남기지 않고 false를 돌려준다.
     */
    private boolean succeed(long userId, Long jobId, String imageKey) {
        if (!members.hold(userId)) {
            // 회원이 없으면 그 회원의 작업 행도 없다. image_generation_jobs.user_id는 users에 ON DELETE CASCADE(V7)라
            // 탈퇴 트랜잭션이 작업을 함께 지웠으므로 FAILED로 바꿀 대상이 없다. 결과 파일은 호출한 쪽에서 지운다.
            return false;
        }
        var job = jobs.findById(jobId).orElse(null);
        if (job == null || job.getStatus() != JobStatus.RUNNING) {
            return false;
        }
        var input = designs.findById(job.getInputDesignId()).orElse(null);
        if (input == null) {
            return false;
        }
        var result = designs.save(DressDesign.generated(job.getUserId(), input.getUsage(), imageKey));
        job.succeed(result.getId());
        return true;
    }

    /**
     * 실패를 기록한다. DB가 잠깐 끊겨 기록하지 못하면 몇 번 다시 시도한다.
     * 끝내 기록하지 못한 작업은 조회할 때 오래 멈춘 작업으로 보고 실패 처리한다 (ImageGenerationService).
     */
    void fail(Long jobId, String errorCode) {
        for (int attempt = 1; attempt <= FAIL_ATTEMPTS; attempt++) {
            try {
                transaction.executeWithoutResult(status -> jobs.findById(jobId)
                        .filter(job -> !job.isFinished())
                        .ifPresent(job -> job.fail(errorCode)));
                return;
            } catch (RuntimeException e) {
                log.error("실패 기록을 남기지 못했습니다 jobId={} attempt={}/{}", jobId, attempt, FAIL_ATTEMPTS, e);
                try {
                    Thread.sleep(500L * attempt);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
        }
    }

    /**
     * 서버가 꺼지면서 끝나지 못한 작업은 실패로 바꿔 화면이 바로 다시 시도할 수 있게 한다.
     * API 서버가 한 대라는 전제다. 같은 DB에 서버를 두 대 이상 붙이면 다른 서버가 처리 중인 작업까지
     * 실패로 바뀌므로, 서버를 늘리기 전에 작업마다 처리 중인 서버를 기록해 자기 작업만 정리하도록 바꿔야 한다.
     */
    @Override
    public void run(ApplicationArguments args) {
        transaction.executeWithoutResult(status -> jobs
                .findByStatusIn(List.of(JobStatus.PENDING, JobStatus.RUNNING))
                .forEach(job -> job.fail(ImageGenerationException.INTERRUPTED)));
    }
}
