package team.dresscode.domain.tour.repository;

import java.util.List;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class FittingWithdrawalRepository {
    private final JdbcTemplate db;

    public FittingWithdrawalRepository(JdbcTemplate db) {
        this.db = db;
    }

    /** 기록에 연결하지 않은 사진도 포함한다. */
    public List<String> photoKeys(long userId) {
        return db.queryForList("SELECT storage_key FROM fitting_photos WHERE user_id = ?", String.class, userId);
    }

    /** users와 참고 이미지를 가리키는 외래 키에 cascade가 없어 회원보다 먼저 지운다. */
    public void deleteAll(long userId) {
        db.update("DELETE FROM fitting_photos WHERE user_id = ?", userId);
        db.update("DELETE FROM fitting_records WHERE user_id = ?", userId);
    }
}
