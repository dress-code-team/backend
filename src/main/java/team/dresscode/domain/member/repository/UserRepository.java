package team.dresscode.domain.member.repository;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class UserRepository {
    private final JdbcTemplate db;

    UserRepository(JdbcTemplate db) {
        this.db = db;
    }

    public record User(long id, String nickname, boolean isNew) {}

    public record Profile(String nickname, boolean terminologyEnabled) {}

    /** 같은 구글 계정의 동시 로그인에도 회원은 하나만 생긴다. 닉네임은 가입할 때만 저장한다. */
    public User findOrCreate(String authSubject, String nickname) {
        boolean isNew = db.update("INSERT IGNORE INTO users (auth_subject, nickname) VALUES (?, ?)",
                authSubject, nickname) == 1;
        return db.queryForObject("SELECT user_id, nickname FROM users WHERE auth_subject = ? FOR SHARE",
                (row, i) -> new User(row.getLong("user_id"), row.getString("nickname"), isNew), authSubject);
    }

    public Profile findProfile(long id) {
        return db.queryForObject("SELECT nickname, terminology_enabled FROM users WHERE user_id = ?",
                (row, i) -> new Profile(row.getString("nickname"), row.getBoolean("terminology_enabled")), id);
    }

    /** null인 값은 그대로 둔다. */
    public void updateProfile(long id, String nickname, Boolean terminologyEnabled) {
        db.update("UPDATE users SET nickname = COALESCE(?, nickname), "
                        + "terminology_enabled = COALESCE(?, terminology_enabled) WHERE user_id = ?",
                nickname, terminologyEnabled, id);
    }

    public boolean exists(long id) {
        return db.queryForObject("SELECT COUNT(*) FROM users WHERE user_id = ?", Integer.class, id) > 0;
    }
}
