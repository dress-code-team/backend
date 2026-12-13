package team.dresscode.domain.design.repository;

import java.util.Optional;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface DressDesignRepository extends JpaRepository<DressDesign, Long> {
    /** 행을 잠그고 읽는다. 같은 디자인을 잠그려는 다른 트랜잭션은 이 트랜잭션이 끝날 때까지 기다린다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT design FROM DressDesign design WHERE design.id = :id")
    Optional<DressDesign> findByIdForUpdate(Long id);
}
