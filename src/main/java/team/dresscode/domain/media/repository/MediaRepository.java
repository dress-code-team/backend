package team.dresscode.domain.media.repository;

import java.sql.Statement;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Repository;

@Repository
public class MediaRepository {
    private final JdbcTemplate db;

    MediaRepository(JdbcTemplate db) {
        this.db = db;
    }

    /** 아직 어느 기록에도 연결하지 않은 사진을 남긴다. 연결은 피팅 저장이 한다. */
    public long insert(long userId, String storageKey, String mimeType, long byteSize) {
        var key = new GeneratedKeyHolder();
        db.update(connection -> {
            var statement = connection.prepareStatement(
                    "INSERT INTO fitting_photos (user_id, storage_key, mime_type, byte_size) VALUES (?, ?, ?, ?)",
                    Statement.RETURN_GENERATED_KEYS);
            statement.setLong(1, userId);
            statement.setString(2, storageKey);
            statement.setString(3, mimeType);
            statement.setLong(4, byteSize);
            return statement;
        }, key);
        return key.getKey().longValue();
    }
}
