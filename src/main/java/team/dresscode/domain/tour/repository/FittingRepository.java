package team.dresscode.domain.tour.repository;

import java.sql.Statement;
import java.util.HashMap;
import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Repository;

@Repository
public class FittingRepository {
    private final JdbcTemplate db;

    public FittingRepository(JdbcTemplate db) {
        this.db = db;
    }

    public long nextNumber(long owner) {
        // This update holds the user's counter lock until the whole fitting commits.
        db.update("""
                INSERT INTO fitting_sequences (owner_user_id, last_no) VALUES (?, 1)
                ON DUPLICATE KEY UPDATE last_no = last_no + 1
                """, owner);
        return db.queryForObject("SELECT last_no FROM fitting_sequences WHERE owner_user_id = ?", Long.class, owner);
    }

    public boolean canAttachDesign(long owner, long designId) {
        var owned = db.queryForList("""
                SELECT id FROM dress_designs
                WHERE id = ? AND owner_user_id = ? AND kind = 'GENERATED' AND usage_type = 'FITTING'
                FOR UPDATE
                """, Long.class, designId, owner);
        return !owned.isEmpty() && !db.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM fitting_records WHERE design_id = ?)", Boolean.class, designId);
    }

    public long insert(long owner, long number, String shop, int rating, String freeText,
            String likedText, String dislikedText, Long designId) {
        var keys = new GeneratedKeyHolder();
        db.update(connection -> {
            var statement = connection.prepareStatement("""
                    INSERT INTO fitting_records
                        (owner_user_id, sequence_no, shop_name, rating, free_text, liked_text, disliked_text, design_id)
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
                WHERE id = ? AND owner_user_id = ? AND fitting_id IS NULL
                """, fittingId, photoId, owner) == 1;
    }

    public Map<String, Long> latestBaseTags(long owner) {
        var tags = new HashMap<String, Long>();
        db.query("""
                SELECT t.category_code, t.tag_id
                FROM design_tags t JOIN dress_designs input ON input.id = t.design_id
                WHERE input.owner_user_id = ? AND input.kind = 'BUILDER_INPUT' AND input.usage_type = 'BASE'
                  AND input.id = (
                    SELECT parent_design_id FROM dress_designs
                    WHERE owner_user_id = ? AND kind = 'GENERATED' AND usage_type = 'BASE'
                    ORDER BY created_at DESC, id DESC LIMIT 1
                  )
                """, rs -> { tags.put(rs.getString(1), rs.getLong(2)); }, owner, owner);
        return tags;
    }
}
