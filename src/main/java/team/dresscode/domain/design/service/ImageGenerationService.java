package team.dresscode.domain.design.service;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import team.dresscode.common.response.ApiException;
import team.dresscode.common.response.ErrorCode;
import team.dresscode.common.storage.ImageStorage;
import team.dresscode.domain.design.repository.DesignKind;
import team.dresscode.domain.design.repository.DesignUsage;
import team.dresscode.domain.design.repository.DressDesignRepository;
import team.dresscode.domain.design.repository.ImageGenerationJob;
import team.dresscode.domain.design.repository.ImageGenerationJobRepository;
import team.dresscode.domain.design.repository.JobStatus;
import team.dresscode.domain.member.repository.UserRepository;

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
    private final Duration stuckAfter;
    private final UserRepository users;
    private final BaseGenerationLimit baseLimit;

    public ImageGenerationService(ImageGenerationJobRepository jobs, DressDesignRepository designs,
            ImageGenerationWorker worker, ImageStorage storage,
            @Qualifier("imageGenerationExecutor") Executor executor, TransactionTemplate transaction,
            @Value("${image-generation.stuck-after}") Duration stuckAfter, UserRepository users,
            BaseGenerationLimit baseLimit) {
        this.jobs = jobs;
        this.designs = designs;
        this.worker = worker;
        this.storage = storage;
        this.executor = executor;
        this.transaction = transaction;
        this.stuckAfter = stuckAfter;
        this.users = users;
        this.baseLimit = baseLimit;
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
        return request(userId, inputDesignId, requestKey, null);
    }

    /** baseDesignId가 있으면 그 그림을 바탕으로 고친다. */
    public Requested request(Long userId, Long inputDesignId, String requestKey, Long baseDesignId) {
        Requested requested;
        try {
            requested = transaction.execute(status -> accept(userId, inputDesignId, requestKey, baseDesignId));
        } catch (DataIntegrityViolationException e) {
            // 같은 requestKey가 서로 다른 입력으로 동시에 들어와 다른 요청이 먼저 접수됐다.
            return reuse(findByRequestKey(userId, requestKey).orElseThrow(() -> e), inputDesignId);
        }
        if (requested.created()) {
            var jobId = requested.job().jobId();
            try {
                executor.execute(() -> worker.process(jobId));
            } catch (RejectedExecutionException e) {
                // 대기열이 가득 찼다. 접수는 됐지만 처리하지 못하므로 실패로 남기고 그 상태를 그대로 알린다.
                worker.fail(jobId, ImageGenerationException.GENERATION_FAILED);
                return new Requested(jobs.findById(jobId).map(this::toResult).orElse(requested.job()), true);
            }
        }
        return requested;
    }

    /**
     * 입력 디자인 행을 잠근 채로 진행 중인 작업을 확인하고 저장한다.
     * 같은 입력에 대한 요청은 requestKey가 달라도 한 번에 하나씩 지나가므로 동시에 눌러도 작업은 하나만 생긴다.
     */
    private Requested accept(Long userId, Long inputDesignId, String requestKey, Long baseDesignId) {
        // 회원 행을 가장 먼저 잠근다. 탈퇴는 회원 행을 잠근 뒤 디자인 행을 지우므로, 디자인 행을 먼저 잠그면
        // 작업 insert의 외래 키 검사와 탈퇴가 서로 기다리는 교착이 난다(MySQL 9.7에서 재현). 탈퇴가 먼저면 401이다.
        // 공유 잠금이면 서로 다른 입력으로 동시에 온 요청이 함께 횟수 확인을 통과하므로 한 번에 하나씩 지나가게 한다.
        if (!users.lock(userId)) {
            throw new ApiException(ErrorCode.AUTH4012);
        }
        // 그다음 디자인 행을 잡는다. 다른 조회를 먼저 하면 그 시점의 스냅샷으로 읽게 돼서(REPEATABLE READ),
        // 잠금을 기다리는 동안 다른 요청이 저장한 작업이 보이지 않는다.
        var locked = designs.findByIdForUpdate(inputDesignId).orElse(null);
        var existing = findByRequestKey(userId, requestKey).orElse(null);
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
        if (inProgress != null && !failIfStuck(inProgress)) {
            // 이 requestKey도 그 작업의 것으로 적어 둔다. 작업이 끝난 뒤 같은 키가 다시 와도 새로 만들지 않는다.
            jobs.addExtraRequestKey(userId, requestKey, inProgress.getId());
            return new Requested(toResult(inProgress), false);
        }
        if (baseDesignId != null) {
            checkBase(userId, baseDesignId, input.getUsage());
        }
        if (input.getUsage() == DesignUsage.BASE) {
            baseLimit.check(userId);
        }
        var job = jobs.saveAndFlush(new ImageGenerationJob(userId, inputDesignId, baseDesignId, requestKey));
        return new Requested(
                new ImageGenerationJobResult(job.getId(), JobStatus.PENDING, inputDesignId, null, null, null), true);
    }

    /** 바탕 그림은 내가 만든 생성 이미지이고 입력과 용도가 같아야 한다. */
    private void checkBase(Long userId, Long baseDesignId, DesignUsage usage) {
        var base = designs.findById(baseDesignId).orElse(null);
        if (base == null || !userId.equals(base.getOwnerUserId())) {
            throw new ApiException(HttpStatus.NOT_FOUND, "DESIGN404", "바탕 이미지를 찾을 수 없습니다.");
        }
        if (base.getKind() != DesignKind.GENERATED || base.getUsage() != usage) {
            throw ApiException.badRequest("바탕 이미지는 같은 용도로 만든 생성 이미지여야 합니다.");
        }
    }

    private Requested reuse(ImageGenerationJob job, Long inputDesignId) {
        if (!job.getInputDesignId().equals(inputDesignId)) {
            throw ApiException.badRequest("이미 다른 입력에 쓴 requestKey입니다. 새 requestKey로 요청해야 합니다.");
        }
        return new Requested(toResult(job), false);
    }

    /** 요청할 때 보낸 키이거나, 만드는 중인 작업을 대신 돌려받았던 키로 작업을 찾는다. */
    private Optional<ImageGenerationJob> findByRequestKey(Long userId, String requestKey) {
        return jobs.findByUserIdAndRequestKey(userId, requestKey)
                .or(() -> jobs.findByExtraRequestKey(userId, requestKey));
    }

    /**
     * 끝나지 않은 채 너무 오래된 작업은 실패로 바꾼다. 바꿨으면 true.
     * 처리하던 서버가 결과도 실패도 남기지 못한 경우에 화면이 계속 기다리지 않게 한다.
     */
    private boolean failIfStuck(ImageGenerationJob job) {
        if (!job.isStuck(Instant.now().minus(stuckAfter))) {
            return false;
        }
        job.fail(ImageGenerationException.INTERRUPTED);
        return true;
    }

    @Transactional
    public ImageGenerationJobResult get(Long userId, Long jobId) {
        return jobs.findByIdAndUserId(jobId, userId)
                .map(job -> {
                    failIfStuck(job);
                    return job;
                })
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
