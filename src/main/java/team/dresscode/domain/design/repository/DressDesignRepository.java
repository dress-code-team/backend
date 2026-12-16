package team.dresscode.domain.design.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface DressDesignRepository extends JpaRepository<DressDesign, Long> {
    /** 행을 잠그고 읽는다. 같은 디자인을 잠그려는 다른 트랜잭션은 이 트랜잭션이 끝날 때까지 기다린다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT design FROM DressDesign design WHERE design.id = :id")
    Optional<DressDesign> findByIdForUpdate(Long id);

    /**
     * 성공한 작업으로 만든 내 이미지를 최근에 끝난 작업부터. usage가 null이면 전체다.
     * 기본 시안을 고르는 {@link ImageGenerationJobRepository#findLatestSucceeded}와 순서 기준이 같아야
     * 홈 카드와 피팅 일치율이 같은 시안을 쓴다.
     */
    @Query(value = """
            SELECT design FROM DressDesign design, ImageGenerationJob job
            WHERE job.resultDesignId = design.id
              AND job.status = team.dresscode.domain.design.repository.JobStatus.SUCCEEDED
              AND design.ownerUserId = :userId
              AND design.kind = team.dresscode.domain.design.repository.DesignKind.GENERATED
              AND (:usage IS NULL OR design.usage = :usage)
            ORDER BY job.finishedAt DESC, job.id DESC
            """, countQuery = """
            SELECT COUNT(design) FROM DressDesign design, ImageGenerationJob job
            WHERE job.resultDesignId = design.id
              AND job.status = team.dresscode.domain.design.repository.JobStatus.SUCCEEDED
              AND design.ownerUserId = :userId
              AND design.kind = team.dresscode.domain.design.repository.DesignKind.GENERATED
              AND (:usage IS NULL OR design.usage = :usage)
            """)
    Page<DressDesign> findGenerated(Long userId, DesignUsage usage, Pageable pageable);

    /** 이 회원의 디자인이 가리키는 파일. 공용 기본 이미지는 소유자가 없어 나오지 않는다. */
    @Query("SELECT design.imageKey FROM DressDesign design WHERE design.ownerUserId = :userId AND design.imageKey IS NOT NULL")
    List<String> findImageKeysByOwner(Long userId);

    /** 이미지가 있는 기본 이미지(CURATED)를 태그와 함께 모두 읽는다. */
    @Query("""
            SELECT DISTINCT design FROM DressDesign design LEFT JOIN FETCH design.tagIdsByCategory
            WHERE design.kind = team.dresscode.domain.design.repository.DesignKind.CURATED
              AND design.imageKey IS NOT NULL
            """)
    List<DressDesign> findCuratedWithTags();

    /** 여러 디자인을 태그와 함께 한 번에 읽는다. */
    @Query("SELECT DISTINCT design FROM DressDesign design LEFT JOIN FETCH design.tagIdsByCategory WHERE design.id IN :ids")
    List<DressDesign> findAllWithTags(Collection<Long> ids);
}
