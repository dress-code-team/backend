package team.dresscode.domain.tour.repository;

import java.sql.Statement;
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
