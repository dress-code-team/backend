package team.dresscode.domain.tour.repository;

import java.util.List;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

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
