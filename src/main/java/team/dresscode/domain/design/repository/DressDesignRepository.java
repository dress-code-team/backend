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

    /** 내가 만든 이미지를 최근 순으로. 만든 시각이 같으면 나중에 만든 것이 앞에 온다. usage가 null이면 전체다. */
    @Query("""
            SELECT design FROM DressDesign design
            WHERE design.ownerUserId = :userId
              AND design.kind = team.dresscode.domain.design.repository.DesignKind.GENERATED
              AND (:usage IS NULL OR design.usage = :usage)
            ORDER BY design.createdAt DESC, design.id DESC
            """)
    Page<DressDesign> findGenerated(Long userId, DesignUsage usage, Pageable pageable);

    /** 여러 디자인을 태그와 함께 한 번에 읽는다. */
    @Query("SELECT DISTINCT design FROM DressDesign design LEFT JOIN FETCH design.tagIdsByCategory WHERE design.id IN :ids")
    List<DressDesign> findAllWithTags(Collection<Long> ids);
}
