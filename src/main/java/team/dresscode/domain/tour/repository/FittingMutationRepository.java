package team.dresscode.domain.tour.repository;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import team.dresscode.domain.tour.controller.dto.UpdateFittingRequest;

@Repository
public class FittingMutationRepository {
    private final JdbcTemplate db;

    public FittingMutationRepository(JdbcTemplate db) {
        this.db = db;
    }

    public record Target(Long designId, long number, String shop, int rating) {}

    public Optional<Target> lock(long owner, long id) {
        // 생성과 같은 회원 행을 먼저 잠가 첨부 교체와 삭제를 직렬화한다.
        return db.query("""
                SELECT r.reference_design_id, r.dress_no, r.shop_name, r.rating
                FROM users u STRAIGHT_JOIN fitting_records r ON r.user_id = u.user_id
                WHERE u.user_id = ? AND r.fitting_id = ? FOR UPDATE
                """, (rs, n) -> new Target(rs.getObject("reference_design_id", Long.class), rs.getLong("dress_no"),
                        rs.getString("shop_name"), rs.getInt("rating")), owner, id).stream().findFirst();
    }

    public Map<String, Long> tags(long id) {
        return db.query("SELECT category_code, tag_id FROM fitting_tags WHERE fitting_id = ?", rs -> {
            var tags = new HashMap<String, Long>();
            while (rs.next()) {
                tags.put(rs.getString("category_code"), rs.getLong("tag_id"));
            }
            return tags;
        }, id);
    }

    public void update(long owner, long id, UpdateFittingRequest patch) {
        db.update("""
                UPDATE fitting_records SET shop_name = COALESCE(?, shop_name), rating = COALESCE(?, rating),
                    free_text = IF(?, ?, free_text), liked_text = IF(?, ?, liked_text),
                    disliked_text = IF(?, ?, disliked_text), reference_design_id = IF(?, ?, reference_design_id)
                WHERE user_id = ? AND fitting_id = ?
                """, patch.shopName, patch.rating, patch.hasFreeText(), patch.freeText,
                patch.hasLikedText(), patch.likedText, patch.hasDislikedText(), patch.dislikedText,
                patch.hasDesignId(), patch.designId, owner, id);
    }

    public void clearTags(long id) {
        db.update("DELETE FROM fitting_tags WHERE fitting_id = ?", id);
    }

    public boolean canKeepOrClaim(long owner, long id, long photo) {
        return !db.queryForList("""
                SELECT media_id FROM fitting_photos WHERE user_id = ? AND media_id = ?
                    AND (fitting_id IS NULL OR fitting_id = ?) FOR UPDATE
                """, Long.class, owner, photo, id).isEmpty();
    }

    public List<Long> attached(long owner, long id) {
        return db.queryForList("""
                SELECT media_id FROM fitting_photos WHERE user_id = ? AND fitting_id = ? FOR UPDATE
                """, Long.class, owner, id);
    }

    public void removePhoto(long owner, long id, long photo) {
        db.update("""
                INSERT INTO fitting_file_cleanup(storage_key)
                SELECT storage_key FROM fitting_photos WHERE user_id = ? AND fitting_id = ? AND media_id = ?
                """, owner, id, photo);
        db.update("DELETE FROM fitting_photos WHERE user_id = ? AND fitting_id = ? AND media_id = ?", owner, id, photo);
    }

    public void removeDesign(long owner, long design) {
        // V2·V7의 FK가 해당 결과의 태그, 생성 작업과 요청 키를 함께 삭제한다.
        db.update("""
                INSERT INTO fitting_file_cleanup(storage_key)
                SELECT image_key FROM dress_designs WHERE user_id = ? AND design_id = ?
                    AND kind = 'GENERATED' AND usage_type = 'FITTING' AND image_key IS NOT NULL
                """, owner, design);
        db.update("""
                DELETE FROM dress_designs WHERE user_id = ? AND design_id = ?
                    AND kind = 'GENERATED' AND usage_type = 'FITTING'
                """, owner, design);
    }

    public void delete(long owner, long id) {
        db.update("DELETE FROM fitting_records WHERE user_id = ? AND fitting_id = ?", owner, id);
    }
}
