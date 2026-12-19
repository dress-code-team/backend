package team.dresscode.domain.design.repository;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** 빌더 입력 하나로 이미지 한 장을 만드는 작업. 다시 만들기는 새 작업으로 남는다. */
@Entity
@Table(name = "image_generation_jobs")
public class ImageGenerationJob {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "job_id")
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "input_design_id", nullable = false)
    private Long inputDesignId;

    @Column(name = "result_design_id")
    private Long resultDesignId;

    /** 바탕으로 삼아 고칠 이전 그림. 없으면 새로 그린다. */
    @Column(name = "base_design_id")
    private Long baseDesignId;

    @Column(name = "request_key", nullable = false, length = 100)
    private String requestKey;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 20)
    private JobStatus status;

    @Column(name = "error_code", length = 50)
    private String errorCode;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "finished_at")
    private Instant finishedAt;

    protected ImageGenerationJob() {
    }

    public ImageGenerationJob(Long userId, Long inputDesignId, String requestKey) {
        this(userId, inputDesignId, null, requestKey);
    }

    public ImageGenerationJob(Long userId, Long inputDesignId, Long baseDesignId, String requestKey) {
        this.userId = userId;
        this.inputDesignId = inputDesignId;
        this.baseDesignId = baseDesignId;
        this.requestKey = requestKey;
        this.status = JobStatus.PENDING;
        this.createdAt = Instant.now();
    }

    public void start() {
        this.status = JobStatus.RUNNING;
    }

    public void succeed(Long resultDesignId) {
        this.status = JobStatus.SUCCEEDED;
        this.resultDesignId = resultDesignId;
        this.finishedAt = Instant.now();
    }

    public void fail(String errorCode) {
        this.status = JobStatus.FAILED;
        this.errorCode = errorCode;
        this.finishedAt = Instant.now();
    }

    /** 끝나지 않은 채로 cutoff보다 전에 접수된 작업. 처리하던 서버가 결과를 남기지 못한 것으로 본다. */
    public boolean isStuck(Instant cutoff) {
        return !isFinished() && createdAt.isBefore(cutoff);
    }

    public boolean isFinished() {
        return status == JobStatus.SUCCEEDED || status == JobStatus.FAILED;
    }

    public Long getId() {
        return id;
    }

    public Long getUserId() {
        return userId;
    }

    public Long getInputDesignId() {
        return inputDesignId;
    }

    public Long getBaseDesignId() {
        return baseDesignId;
    }

    public Long getResultDesignId() {
        return resultDesignId;
    }

    public String getRequestKey() {
        return requestKey;
    }

    public JobStatus getStatus() {
        return status;
    }

    public String getErrorCode() {
        return errorCode;
    }

    public Instant getFinishedAt() {
        return finishedAt;
    }
}
