package team.dresscode.domain.design.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface ImageGenerationJobRepository extends JpaRepository<ImageGenerationJob, Long> {
    Optional<ImageGenerationJob> findByUserIdAndRequestKey(Long userId, String requestKey);

    Optional<ImageGenerationJob> findByIdAndUserId(Long id, Long userId);

    List<ImageGenerationJob> findByStatusIn(List<JobStatus> statuses);

    Optional<ImageGenerationJob> findFirstByUserIdAndInputDesignIdAndStatusInOrderByIdDesc(
            Long userId, Long inputDesignId, List<JobStatus> statuses);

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
