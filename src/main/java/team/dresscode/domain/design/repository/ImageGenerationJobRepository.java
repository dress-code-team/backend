package team.dresscode.domain.design.repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface ImageGenerationJobRepository extends JpaRepository<ImageGenerationJob, Long> {
    Optional<ImageGenerationJob> findByUserIdAndRequestKey(Long userId, String requestKey);

    /** 만드는 중인 작업을 대신 돌려받았던 requestKey로 그 작업을 찾는다. */
    @Query(value = """
            SELECT job.* FROM image_generation_jobs job
            JOIN image_generation_job_request_keys extra ON extra.job_id = job.job_id
            WHERE extra.user_id = :userId AND extra.request_key = :requestKey
            """, nativeQuery = true)
    Optional<ImageGenerationJob> findByExtraRequestKey(Long userId, String requestKey);

    @Modifying
    @Query(value = """
            INSERT INTO image_generation_job_request_keys (user_id, request_key, job_id)
            VALUES (:userId, :requestKey, :jobId)
            """, nativeQuery = true)
    void addExtraRequestKey(Long userId, String requestKey, Long jobId);

    Optional<ImageGenerationJob> findByIdAndUserId(Long id, Long userId);

    /** 생성된 이미지를 만든 작업. 이미지가 어떤 빌더 입력에서 나왔는지 찾을 때 쓴다. */
    List<ImageGenerationJob> findByResultDesignIdIn(Collection<Long> resultDesignIds);

    List<ImageGenerationJob> findByStatusIn(List<JobStatus> statuses);

    Optional<ImageGenerationJob> findFirstByUserIdAndInputDesignIdAndStatusInOrderByIdDesc(
            Long userId, Long inputDesignId, List<JobStatus> statuses);

    /** 성공했거나 만드는 중인 기본 시안(BASE) 작업 수. activeAfter보다 먼저 접수돼 멈춘 작업은 빼고 센다. */
    @Query("""
            SELECT COUNT(job) FROM ImageGenerationJob job, DressDesign input
            WHERE input.id = job.inputDesignId
              AND job.userId = :userId
              AND input.usage = team.dresscode.domain.design.repository.DesignUsage.BASE
              AND (job.status = team.dresscode.domain.design.repository.JobStatus.SUCCEEDED
                OR (job.status IN (team.dresscode.domain.design.repository.JobStatus.PENDING,
                        team.dresscode.domain.design.repository.JobStatus.RUNNING)
                    AND job.createdAt >= :activeAfter))
            """)
    long countBaseInUse(Long userId, Instant activeAfter);

    /** 가장 최근에 성공한 작업부터. 완료 시각이 같으면 나중에 만든 작업이 앞에 온다. */
    @Query("""
            SELECT job FROM ImageGenerationJob job, DressDesign input
            WHERE input.id = job.inputDesignId
              AND job.userId = :userId AND input.usage = :usage
              AND job.status = team.dresscode.domain.design.repository.JobStatus.SUCCEEDED
            ORDER BY job.finishedAt DESC, job.id DESC
            """)
    List<ImageGenerationJob> findLatestSucceeded(Long userId, DesignUsage usage, Limit limit);
}
