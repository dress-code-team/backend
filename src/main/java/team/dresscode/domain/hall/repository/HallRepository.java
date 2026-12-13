package team.dresscode.domain.hall.repository;

import java.util.Optional;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class HallRepository {
    public record Hall(long userId, String mood, String size, String name) {}

    private final JdbcTemplate db;

    HallRepository(JdbcTemplate db) {
        this.db = db;
    }

    /** 사용자당 한 행이다. 이미 있으면 덮어쓴다. */
    public void save(Hall hall) {
        db.update("INSERT INTO user_halls (user_id, mood, size, name) VALUES (?, ?, ?, ?) AS saved "
                        + "ON DUPLICATE KEY UPDATE mood = saved.mood, size = saved.size, name = saved.name",
                hall.userId(), hall.mood(), hall.size(), hall.name());
    }

    public Optional<Hall> findByUserId(long userId) {
        return db.query("SELECT user_id, mood, size, name FROM user_halls WHERE user_id = ?",
                (row, i) -> new Hall(row.getLong("user_id"), row.getString("mood"), row.getString("size"),
                        row.getString("name")),
                userId).stream().findFirst();
    }
}
