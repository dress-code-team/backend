package team.dresscode.domain.taste.repository;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class TasteFeedbackRepository {
    /** 평가 한 건과 그 이미지의 저장 위치. */
    public record Feedback(long feedbackId, long designId, String imageKey, Preference preference, Instant createdAt) {
    }

    /** 태그 하나가 받은 좋아요 수와 싫어요 수. lastLikedMicros는 마지막으로 좋아요를 누른 시각이고 좋아요가 없으면 0이다. */
    public record TagCount(String categoryCode, long tagId, int likeCount, int dislikeCount,
            long lastLikedMicros) {
    }

    private final JdbcTemplate db;

    public TasteFeedbackRepository(JdbcTemplate db) {
        this.db = db;
    }

    /** 기본 이미지(CURATED)일 때만 true다. */
    public boolean isCuratedDesign(long designId) {
        return Boolean.TRUE.equals(db.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM dress_designs WHERE design_id = ? AND kind = 'CURATED')",
                Boolean.class, designId));
    }

    /** 이미 남긴 평가를 바꾼다. 바꿀 평가가 없으면 false다. */
    public boolean update(long userId, long designId, Preference preference) {
        return db.update("""
                UPDATE taste_feedback SET preference = ?, updated_at = CURRENT_TIMESTAMP(6)
                WHERE user_id = ? AND design_id = ?
                """, preference.name(), userId, designId) > 0;
    }

    /** 같은 이미지의 평가가 이미 있으면 DuplicateKeyException이 난다. */
    public void insert(long userId, long designId, Preference preference) {
        db.update("INSERT INTO taste_feedback (user_id, design_id, preference) VALUES (?, ?, ?)",
                userId, designId, preference.name());
    }

    public Optional<Feedback> find(long userId, long designId) {
        return db.query(SELECT_FEEDBACK + " WHERE feedback.user_id = ? AND feedback.design_id = ?",
                TasteFeedbackRepository::feedback, userId, designId).stream().findFirst();
    }

    /** 최근에 누른 것부터. preference가 null이면 전체다. */
    public List<Feedback> findRecent(long userId, Preference preference, int limit, long offset) {
        var name = preference == null ? null : preference.name();
        return db.query(SELECT_FEEDBACK + """
                 WHERE feedback.user_id = ? AND (? IS NULL OR feedback.preference = ?)
                ORDER BY feedback.updated_at DESC, feedback.feedback_id DESC LIMIT ? OFFSET ?
                """, TasteFeedbackRepository::feedback, userId, name, name, limit, offset);
    }

    public long count(long userId, Preference preference) {
        var name = preference == null ? null : preference.name();
        return db.queryForObject(
                "SELECT COUNT(*) FROM taste_feedback WHERE user_id = ? AND (? IS NULL OR preference = ?)",
                Long.class, userId, name, name);
    }

    /** 내가 평가한 이미지들의 태그별 좋아요 수와 싫어요 수, 마지막으로 좋아요를 누른 시각(없으면 0). 평가가 없는 태그는 나오지 않는다. */
    public List<TagCount> countByTag(long userId) {
        return db.query("""
                SELECT tag.category_code, tag.tag_id,
                       SUM(feedback.preference = 'LIKE') AS like_count,
                       SUM(feedback.preference = 'DISLIKE') AS dislike_count,
                       COALESCE(MAX(CASE WHEN feedback.preference = 'LIKE'
                           THEN CAST(UNIX_TIMESTAMP(feedback.updated_at) * 1000000 AS SIGNED) END), 0) AS last_liked_micros
                FROM taste_feedback feedback
                JOIN design_tags tag ON tag.design_id = feedback.design_id
                WHERE feedback.user_id = ?
                GROUP BY tag.category_code, tag.tag_id
                """, (rs, row) -> new TagCount(rs.getString("category_code"), rs.getLong("tag_id"),
                        rs.getInt("like_count"), rs.getInt("dislike_count"), rs.getLong("last_liked_micros")), userId);
    }

    private static final String SELECT_FEEDBACK = """
            SELECT feedback.feedback_id, feedback.design_id, design.image_key, feedback.preference,
                   CAST(UNIX_TIMESTAMP(feedback.created_at) * 1000000 AS SIGNED) AS created_micros
            FROM taste_feedback feedback JOIN dress_designs design ON design.design_id = feedback.design_id
            """;

    private static Feedback feedback(java.sql.ResultSet rs, int row) throws java.sql.SQLException {
        return new Feedback(rs.getLong("feedback_id"), rs.getLong("design_id"), rs.getString("image_key"),
                Preference.valueOf(rs.getString("preference")),
                // 연결의 시간대 설정과 상관없이 같은 시각이 나오도록 초 단위 숫자로 읽는다.
                Instant.EPOCH.plus(rs.getLong("created_micros"), ChronoUnit.MICROS));
    }
}
