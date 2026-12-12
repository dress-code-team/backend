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

    public ImageGenerationService(ImageGenerationJobRepository jobs, DressDesignRepository designs,
            ImageGenerationWorker worker, ImageStorage storage,
            @Qualifier("imageGenerationExecutor") Executor executor) {
        this.jobs = jobs;
        this.designs = designs;
        this.worker = worker;
        this.storage = storage;
        this.executor = executor;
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
     * 접수가 커밋된 뒤에 처리를 맡겨야 하므로 이 메서드는 트랜잭션으로 묶지 않는다.
     */
    public Requested request(Long userId, Long inputDesignId, String requestKey) {
        var existing = jobs.findByUserIdAndRequestKey(userId, requestKey).orElse(null);
        if (existing != null) {
            return reuse(existing, inputDesignId);
        }
        var input = designs.findById(inputDesignId)
                .filter(design -> userId.equals(design.getOwnerUserId()))
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "DESIGN404", "입력 디자인을 찾을 수 없습니다."));
        if (input.getKind() != DesignKind.BUILDER_INPUT) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "DESIGN4003", "빌더 입력으로만 이미지를 만들 수 있습니다.");
        }

        // 같은 입력으로 아직 만드는 중이면 새로 만들지 않는다. 버튼을 연달아 눌러도 한 번만 생성한다.
        var inProgress = jobs.findFirstByUserIdAndInputDesignIdAndStatusInOrderByIdDesc(
                userId, inputDesignId, List.of(JobStatus.PENDING, JobStatus.RUNNING)).orElse(null);
        if (inProgress != null) {
            return new Requested(toResult(inProgress), false);
        }

        ImageGenerationJob job;
        try {
            job = jobs.saveAndFlush(new ImageGenerationJob(userId, inputDesignId, requestKey));
        } catch (DataIntegrityViolationException e) {
            // 같은 requestKey가 동시에 들어와 다른 요청이 먼저 접수됐다.
            return reuse(jobs.findByUserIdAndRequestKey(userId, requestKey).orElseThrow(() -> e), inputDesignId);
        }
        var jobId = job.getId();
        try {
            executor.execute(() -> worker.process(jobId));
        } catch (RejectedExecutionException e) {
            worker.fail(jobId, ImageGenerationException.GENERATION_FAILED);
        }
        return new Requested(new ImageGenerationJobResult(jobId, JobStatus.PENDING, inputDesignId, null, null, null), true);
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
