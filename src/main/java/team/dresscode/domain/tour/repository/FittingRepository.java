package team.dresscode.domain.tour.repository;

import java.sql.Statement;
import java.time.Instant;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Repository;

@Repository
public class FittingRepository {
    private final JdbcTemplate db;

    public FittingRepository(JdbcTemplate db) {
        this.db = db;
    }

    public record Entry(long id, long number, String shop, int rating, String imageKey, Long firstPhotoId,
            Map<String, Long> tags) {}
    public record Evaluation(String freeText, String liked, String disliked, Long designId, Instant createdAt) {}

    public List<Entry> findAll(long owner) {
        return db.query("""
                SELECT f.fitting_id, f.dress_no, f.shop_name, f.rating, t.category_code, t.tag_id, d.image_key,
                       (SELECT MIN(p.media_id) FROM fitting_photos p
                        WHERE p.fitting_id = f.fitting_id AND p.user_id = f.user_id) AS first_photo_id
                FROM fitting_records f LEFT JOIN fitting_tags t ON t.fitting_id = f.fitting_id
                LEFT JOIN dress_designs d ON d.design_id = f.reference_design_id AND d.user_id = f.user_id
                WHERE f.user_id = ?
                """, rs -> {
            var records = new LinkedHashMap<Long, Entry>();
            while (rs.next()) {
                long id = rs.getLong("fitting_id");
                var entry = records.get(id);
                if (entry == null) {
                    entry = new Entry(id, rs.getLong("dress_no"), rs.getString("shop_name"),
                            rs.getInt("rating"), rs.getString("image_key"),
                            rs.getObject("first_photo_id", Long.class), new HashMap<>());
                    records.put(id, entry);
                }
                String category = rs.getString("category_code");
                if (category != null) {
                    entry.tags().put(category, rs.getLong("tag_id"));
                }
            }
            return List.copyOf(records.values());
        }, owner);
    }

    public Optional<Evaluation> evaluation(long owner, long id) {
        return db.query("""
                SELECT f.free_text, f.liked_text, f.disliked_text, d.design_id, f.created_at
                FROM fitting_records f LEFT JOIN dress_designs d
                    ON d.design_id = f.reference_design_id AND d.user_id = f.user_id
                WHERE f.user_id = ? AND f.fitting_id = ?
                """, (rs, row) -> new Evaluation(rs.getString("free_text"), rs.getString("liked_text"),
                        rs.getString("disliked_text"), rs.getObject("design_id", Long.class),
                        rs.getTimestamp("created_at").toInstant()), owner, id).stream().findFirst();
    }

    public List<Long> photoIds(long owner, long id) {
        return db.queryForList("""
                SELECT media_id FROM fitting_photos WHERE user_id = ? AND fitting_id = ? ORDER BY media_id
                """, Long.class, owner, id);
    }

    public record PhotoFile(String key, String mimeType) {}

    public Optional<PhotoFile> photo(long owner, long mediaId) {
        return db.query("""
                SELECT storage_key, mime_type FROM fitting_photos
                WHERE user_id = ? AND media_id = ? AND fitting_id IS NOT NULL
                """, (rs, row) -> new PhotoFile(rs.getString("storage_key"), rs.getString("mime_type")),
                owner, mediaId).stream().findFirst();
    }

    public OptionalLong nextNumber(long owner) {
        int updated = db.update("UPDATE users SET next_fitting_no = next_fitting_no + 1 WHERE user_id = ?", owner);
        if (updated == 0) {
            return OptionalLong.empty();
        }
        // UPDATE가 획득한 회원 행 잠금은 피팅 생성 트랜잭션이 종료될 때 풀린다.
        return OptionalLong.of(db.queryForObject(
                "SELECT next_fitting_no - 1 FROM users WHERE user_id = ?", Long.class, owner));
    }

    public boolean canAttachDesign(long owner, long designId) {
        var owned = db.queryForList("""
                SELECT design_id FROM dress_designs
                WHERE design_id = ? AND user_id = ? AND kind = 'GENERATED' AND usage_type = 'FITTING'
                FOR UPDATE
                """, Long.class, designId, owner);
        return !owned.isEmpty() && !db.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM fitting_records WHERE reference_design_id = ?)", Boolean.class, designId);
    }

    public long insert(long owner, long number, String shop, int rating, String freeText,
            String likedText, String dislikedText, Long designId) {
        var keys = new GeneratedKeyHolder();
        db.update(connection -> {
            var statement = connection.prepareStatement("""
                    INSERT INTO fitting_records
                        (user_id, dress_no, shop_name, rating, free_text, liked_text, disliked_text, reference_design_id)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                    """, Statement.RETURN_GENERATED_KEYS);
            statement.setLong(1, owner);
            statement.setLong(2, number);
            statement.setString(3, shop);
            statement.setInt(4, rating);
            statement.setString(5, freeText);
            statement.setString(6, likedText);
            statement.setString(7, dislikedText);
            statement.setObject(8, designId);
            return statement;
        }, keys);
        return keys.getKey().longValue();
    }

    public void addTag(long fittingId, String category, long tagId) {
        db.update("INSERT INTO fitting_tags (fitting_id, category_code, tag_id) VALUES (?, ?, ?)",
                fittingId, category, tagId);
    }

    public boolean claimPhoto(long owner, long fittingId, long photoId) {
        return db.update("""
                UPDATE fitting_photos SET fitting_id = ?
                WHERE media_id = ? AND user_id = ? AND fitting_id IS NULL
                """, fittingId, photoId, owner) == 1;
    }

}
