package team.dresscode.domain.design.service;

import java.util.List;
import java.util.Objects;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import team.dresscode.common.storage.ImageStorage;
import team.dresscode.domain.design.repository.DressDesign;
import team.dresscode.domain.design.repository.DressDesignRepository;
import team.dresscode.domain.design.repository.ImageGenerationJobRepository;
import team.dresscode.domain.design.repository.JobStatus;

/**
 * 접수된 작업을 뒤에서 처리한다.
 * 이미지 생성은 오래 걸리므로 그동안 DB 트랜잭션을 잡지 않는다.
 */
@Component
public class ImageGenerationWorker implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(ImageGenerationWorker.class);
    private static final String FOLDER = "designs";

    private final ImageGenerationJobRepository jobs;
    private final DressDesignRepository designs;
    private final StyleTagReader styleTags;
    private final DressPromptBuilder prompts;
    private final ImageGenerator generator;
    private final ImageStorage storage;
    private final TransactionTemplate transaction;

    ImageGenerationWorker(ImageGenerationJobRepository jobs, DressDesignRepository designs, StyleTagReader styleTags,
            DressPromptBuilder prompts, ImageGenerator generator, ImageStorage storage, TransactionTemplate transaction) {
        this.jobs = jobs;
        this.designs = designs;
        this.styleTags = styleTags;
        this.prompts = prompts;
        this.generator = generator;
        this.storage = storage;
        this.transaction = transaction;
    }

    public void process(Long jobId) {
        try {
            var prompt = transaction.execute(status -> start(jobId));
            if (prompt == null) {
                return;
            }
            var image = generator.generate(prompt);
            var imageKey = storage.save(FOLDER, image.extension(), image.content());
            transaction.executeWithoutResult(status -> succeed(jobId, imageKey));
        } catch (ImageGenerationException e) {
            log.warn("이미지 생성 실패 jobId={} errorCode={} ({})", jobId, e.errorCode(), e.getMessage());
            fail(jobId, e.errorCode());
        } catch (RuntimeException e) {
            log.error("이미지 생성 처리 중 오류 jobId={}", jobId, e);
            fail(jobId, ImageGenerationException.GENERATION_FAILED);
        }
    }

    /** 대기 중인 작업만 시작한다. 시작했으면 프롬프트를, 아니면 null을 돌려준다. */
    private String start(Long jobId) {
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
        return prompts.build(tags, input.getFreeText());
    }

    /** 결과 디자인을 만들고 작업을 성공으로 바꾸는 일을 한 번에 한다. 그 사이 작업이 지워졌으면 아무것도 남기지 않는다. */
    private void succeed(Long jobId, String imageKey) {
        var job = jobs.findById(jobId).orElse(null);
        var input = job == null ? null : designs.findById(job.getInputDesignId()).orElse(null);
        if (input == null) {
            return;
        }
        var result = designs.save(DressDesign.generated(job.getUserId(), input.getUsage(), imageKey));
        job.succeed(result.getId());
    }

    void fail(Long jobId, String errorCode) {
        transaction.executeWithoutResult(status -> jobs.findById(jobId)
                .filter(job -> !job.isFinished())
                .ifPresent(job -> job.fail(errorCode)));
    }

    /** 서버가 꺼지면서 끝나지 못한 작업은 실패로 바꿔 화면이 다시 시도할 수 있게 한다. */
    @Override
    public void run(ApplicationArguments args) {
        transaction.executeWithoutResult(status -> jobs
                .findByStatusIn(List.of(JobStatus.PENDING, JobStatus.RUNNING))
                .forEach(job -> job.fail(ImageGenerationException.INTERRUPTED)));
    }
}
