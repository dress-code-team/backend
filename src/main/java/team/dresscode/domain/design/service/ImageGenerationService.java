package team.dresscode.domain.design.service;

import java.util.List;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import team.dresscode.common.response.ApiException;
import team.dresscode.common.storage.ImageStorage;
import team.dresscode.domain.design.repository.DesignKind;
import team.dresscode.domain.design.repository.DressDesignRepository;
import team.dresscode.domain.design.repository.ImageGenerationJob;
import team.dresscode.domain.design.repository.ImageGenerationJobRepository;
import team.dresscode.domain.design.repository.JobStatus;

@Service
public class ImageGenerationService {
    /** 접수 결과. created가 false면 이미 접수된 작업이다 (같은 requestKey이거나 같은 입력으로 진행 중). */
    public record Requested(ImageGenerationJobResult job, boolean created) {
    }

    private final ImageGenerationJobRepository jobs;
    private final DressDesignRepository designs;
    private final ImageGenerationWorker worker;
    private final ImageStorage storage;
    private final Executor executor;
    private final TransactionTemplate transaction;

    public ImageGenerationService(ImageGenerationJobRepository jobs, DressDesignRepository designs,
            ImageGenerationWorker worker, ImageStorage storage,
            @Qualifier("imageGenerationExecutor") Executor executor, TransactionTemplate transaction) {
        this.jobs = jobs;
        this.designs = designs;
        this.worker = worker;
        this.storage = storage;
        this.executor = executor;
        this.transaction = transaction;
    }

    /** 한 번에 두 장까지 만들고 나머지는 차례를 기다린다. */
    @Bean
    static ThreadPoolTaskExecutor imageGenerationExecutor() {
        var executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(2);
        executor.setQueueCapacity(100);
        executor.setThreadNamePrefix("image-generation-");
        return executor;
    }

    /**
     * 작업을 접수하고 바로 돌려준다. 생성은 뒤에서 한다.
     * 접수가 커밋된 뒤에 처리를 맡겨야 하므로 접수만 트랜잭션으로 묶고, 처리는 그 밖에서 맡긴다.
     */
    public Requested request(Long userId, Long inputDesignId, String requestKey) {
        Requested requested;
        try {
            requested = transaction.execute(status -> accept(userId, inputDesignId, requestKey));
        } catch (DataIntegrityViolationException e) {
            // 같은 requestKey가 서로 다른 입력으로 동시에 들어와 다른 요청이 먼저 접수됐다.
            return reuse(jobs.findByUserIdAndRequestKey(userId, requestKey).orElseThrow(() -> e), inputDesignId);
        }
        if (requested.created()) {
            var jobId = requested.job().jobId();
            try {
                executor.execute(() -> worker.process(jobId));
            } catch (RejectedExecutionException e) {
                worker.fail(jobId, ImageGenerationException.GENERATION_FAILED);
            }
        }
        return requested;
    }

    /**
     * 입력 디자인 행을 잠근 채로 진행 중인 작업을 확인하고 저장한다.
     * 같은 입력에 대한 요청은 requestKey가 달라도 한 번에 하나씩 지나가므로 동시에 눌러도 작업은 하나만 생긴다.
     */
    private Requested accept(Long userId, Long inputDesignId, String requestKey) {
        // 잠금을 가장 먼저 잡는다. 다른 조회를 먼저 하면 그 시점의 스냅샷으로 읽게 돼서(REPEATABLE READ),
        // 잠금을 기다리는 동안 다른 요청이 저장한 작업이 보이지 않는다.
        var locked = designs.findByIdForUpdate(inputDesignId).orElse(null);
        var existing = jobs.findByUserIdAndRequestKey(userId, requestKey).orElse(null);
        if (existing != null) {
            return reuse(existing, inputDesignId);
        }
        if (locked == null || !userId.equals(locked.getOwnerUserId())) {
            throw new ApiException(HttpStatus.NOT_FOUND, "DESIGN404", "입력 디자인을 찾을 수 없습니다.");
        }
        var input = locked;
        if (input.getKind() != DesignKind.BUILDER_INPUT) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "DESIGN4003", "빌더 입력으로만 이미지를 만들 수 있습니다.");
        }
        var inProgress = jobs.findFirstByUserIdAndInputDesignIdAndStatusInOrderByIdDesc(
                userId, inputDesignId, List.of(JobStatus.PENDING, JobStatus.RUNNING)).orElse(null);
        if (inProgress != null) {
            return new Requested(toResult(inProgress), false);
        }
        var job = jobs.saveAndFlush(new ImageGenerationJob(userId, inputDesignId, requestKey));
        return new Requested(
                new ImageGenerationJobResult(job.getId(), JobStatus.PENDING, inputDesignId, null, null, null), true);
    }

    private Requested reuse(ImageGenerationJob job, Long inputDesignId) {
        if (!job.getInputDesignId().equals(inputDesignId)) {
            throw ApiException.badRequest("이미 다른 입력에 쓴 requestKey입니다. 새 requestKey로 요청해야 합니다.");
        }
        return new Requested(toResult(job), false);
    }

    @Transactional(readOnly = true)
    public ImageGenerationJobResult get(Long userId, Long jobId) {
        return jobs.findByIdAndUserId(jobId, userId)
                .map(this::toResult)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "DESIGN404", "이미지 생성 작업을 찾을 수 없습니다."));
    }

    private ImageGenerationJobResult toResult(ImageGenerationJob job) {
        var resultDesign = job.getResultDesignId() == null ? null : designs.findById(job.getResultDesignId())
                .map(design -> new ImageGenerationJobResult.ResultDesign(
                        design.getId(), design.getKind(), storage.urlOf(design.getImageKey())))
                .orElse(null);
        return new ImageGenerationJobResult(job.getId(), job.getStatus(), job.getInputDesignId(),
                resultDesign, job.getErrorCode(), job.getFinishedAt());
    }
}
