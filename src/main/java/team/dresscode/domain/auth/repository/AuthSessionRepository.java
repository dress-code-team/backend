package team.dresscode.domain.auth.repository;

import java.sql.PreparedStatement;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Repository;

/** 로그인한 기기마다 세션 한 행을 갖는다. 리프레시 토큰은 해시만 저장한다. */
@Repository
public class AuthSessionRepository {
    public record Session(long sessionId, long userId) {}

    private final JdbcTemplate db;

    AuthSessionRepository(JdbcTemplate db) {
        this.db = db;
    }

    public long create(long userId, String refreshDigest, Instant expiresAt) {
        var key = new GeneratedKeyHolder();
        db.update(connection -> {
            PreparedStatement statement = connection.prepareStatement(
                    "INSERT INTO auth_sessions (user_id, refresh_digest, expires_at) VALUES (?, ?, ?)",
                    Statement.RETURN_GENERATED_KEYS);
            statement.setLong(1, userId);
            statement.setString(2, refreshDigest);
            statement.setTimestamp(3, Timestamp.from(expiresAt));
            return statement;
        }, key);
        return key.getKey().longValue();
    }

    /** 행을 잠그므로 트랜잭션 안에서 호출한다. */
    public Optional<Session> findForUpdate(String refreshDigest, Instant now) {
        return db.query(
                "SELECT session_id, user_id FROM auth_sessions "
                        + "WHERE refresh_digest = ? AND expires_at > ? FOR UPDATE",
                (row, i) -> new Session(row.getLong("session_id"), row.getLong("user_id")),
                refreshDigest, Timestamp.from(now)).stream().findFirst();
    }

    public void rotate(long sessionId, String refreshDigest, Instant expiresAt) {
        db.update("UPDATE auth_sessions SET refresh_digest = ?, expires_at = ? WHERE session_id = ?",
                refreshDigest, Timestamp.from(expiresAt), sessionId);
    }

    public void delete(long sessionId, long userId) {
        db.update("DELETE FROM auth_sessions WHERE session_id = ? AND user_id = ?", sessionId, userId);
    }
}
