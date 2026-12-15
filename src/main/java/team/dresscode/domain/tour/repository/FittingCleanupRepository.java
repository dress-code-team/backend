package team.dresscode.domain.tour.repository;

import java.util.List;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class FittingCleanupRepository {
    private final JdbcTemplate db;

    public FittingCleanupRepository(JdbcTemplate db) {
        this.db = db;
    }

    public record FileTask(long id, String key) {}

    public List<FileTask> due() {
        return db.query("""
                SELECT cleanup_id, storage_key FROM fitting_file_cleanup
                WHERE retry_at <= CURRENT_TIMESTAMP(6) ORDER BY retry_at, cleanup_id LIMIT 100
                """, (rs, n) -> new FileTask(rs.getLong(1), rs.getString(2)));
    }

    public void enqueue(List<String> keys) {
        if (keys.isEmpty()) {
            // 지울 파일이 없는 회원도 있다. 빈 배치를 DB 드라이버에 맡기지 않는다.
            return;
        }
        db.batchUpdate("INSERT INTO fitting_file_cleanup(storage_key) VALUES (?)",
                keys.stream().map(key -> new Object[] {key}).toList());
    }

    /** 호출한 쪽의 트랜잭션과 상관없이 바로 커밋한다. 롤백된 트랜잭션 뒤에도 키가 남아야 한다. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void enqueueInNewTransaction(String key) {
        enqueue(List.of(key));
    }

    // 피팅은 파일 키 대신 fitting_records.reference_design_id로 dress_designs.design_id를 참조한다
    // (V3 외래 키, V5 열 이름 변경). 파일 키는 V7의 dress_designs.image_key에 있다.
    // 다른 피팅이나 기본 시안이 같은 파일을 쓸 수 있으므로 회원이나 디자인 ID로 범위를 좁히지 않는다.
    public boolean stillReferenced(String key) {
        return db.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM fitting_photos WHERE storage_key = ?)
                    OR EXISTS(SELECT 1 FROM dress_designs WHERE image_key = ?)
                """, Boolean.class, key, key);
    }

    public void complete(long id) {
        db.update("DELETE FROM fitting_file_cleanup WHERE cleanup_id = ?", id);
    }

    public void retry(long id) {
        db.update("UPDATE fitting_file_cleanup SET retry_at = CURRENT_TIMESTAMP(6) + INTERVAL 1 MINUTE WHERE cleanup_id = ?", id);
    }
}
