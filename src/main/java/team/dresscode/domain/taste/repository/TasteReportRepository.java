package team.dresscode.domain.taste.repository;

import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Repository;

@Repository
public class TasteReportRepository {
    private final JdbcTemplate db;

    public TasteReportRepository(JdbcTemplate db) {
        this.db = db;
    }

    public record Fitting(int rating, String likedText, String dislikedText, List<String> tags) {}
    public record Hall(String mood, String size) {}
    public record Input(List<Fitting> fittings, Hall hall) {}
    public record ReportRow(long id, String status, int count, String resultJson) {}

    private static final RowMapper<ReportRow> REPORT = (rs, row) -> new ReportRow(
            rs.getLong("report_id"), rs.getString("status"), rs.getInt("record_count"), rs.getString("result_json"));

    public Optional<ReportRow> latestSuccess(long owner) {
        // 회원별 분석은 한 번에 하나만 실행하므로 성공본의 접수 순서와 완료 순서가 같다.
        return db.query("""
                SELECT report_id, status, record_count, result_json FROM taste_reports
                WHERE user_id = ? AND status = 'SUCCEEDED'
                ORDER BY report_id DESC LIMIT 1
                """, REPORT, owner).stream().findFirst();
    }

    public Optional<ReportRow> findOwned(long owner, long id) {
        return db.query("""
                SELECT report_id, status, record_count, result_json FROM taste_reports
                WHERE user_id = ? AND report_id = ?
                """, REPORT, owner, id).stream().findFirst();
    }

    public boolean lockUser(long userId) {
        return !db.queryForList("SELECT user_id FROM users WHERE user_id = ? FOR UPDATE", Long.class, userId).isEmpty();
    }

    public boolean active(long userId) {
        return db.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM taste_reports WHERE user_id = ? AND status IN ('PENDING','RUNNING'))
                """, Boolean.class, userId);
    }

    public Input snapshot(long userId) {
        var fittings = db.query("""
                SELECT f.fitting_id, f.rating, f.liked_text, f.disliked_text, s.label
                FROM fitting_records f
                LEFT JOIN fitting_tags t ON t.fitting_id = f.fitting_id
                LEFT JOIN style_tags s ON s.tag_id = t.tag_id AND s.category_code = t.category_code
                WHERE f.user_id = ? ORDER BY f.dress_no, t.category_code
                """, rs -> {
            var records = new LinkedHashMap<Long, Fitting>();
            while (rs.next()) {
                long id = rs.getLong("fitting_id");
                if (!records.containsKey(id)) {
                    records.put(id, new Fitting(rs.getInt("rating"), rs.getString("liked_text"),
                            rs.getString("disliked_text"), new ArrayList<>()));
                }
                String label = rs.getString("label");
                if (label != null) {
                    records.get(id).tags().add(label);
                }
            }
            return List.copyOf(records.values());
        }, userId);
        var hall = db.query("SELECT mood, size FROM user_halls WHERE user_id = ?",
                (rs, row) -> new Hall(rs.getString("mood"), rs.getString("size")), userId);
        return new Input(fittings, hall.isEmpty() ? null : hall.getFirst());
    }

    public long insert(long owner, int count) {
        var keys = new GeneratedKeyHolder();
        db.update(connection -> {
            var statement = connection.prepareStatement("""
                    INSERT INTO taste_reports(user_id, status, record_count) VALUES (?, 'PENDING', ?)
                    """, Statement.RETURN_GENERATED_KEYS);
            statement.setLong(1, owner);
            statement.setInt(2, count);
            return statement;
        }, keys);
        return keys.getKey().longValue();
    }

    public boolean start(long id) {
        return db.update("UPDATE taste_reports SET status = 'RUNNING' WHERE report_id = ? AND status = 'PENDING'", id) == 1;
    }

    public void succeed(long id, String result) {
        db.update("""
                UPDATE taste_reports SET status = 'SUCCEEDED', finished_at = NOW(6), result_json = ?
                WHERE report_id = ? AND status = 'RUNNING'
                """, result, id);
    }

    public void fail(long id) {
        db.update("""
                UPDATE taste_reports SET status = 'FAILED', finished_at = NOW(6)
                WHERE report_id = ? AND status IN ('PENDING','RUNNING')
                """, id);
    }

    public void interruptUnfinished() {
        db.update("""
                UPDATE taste_reports SET status = 'FAILED', finished_at = NOW(6)
                WHERE status IN ('PENDING','RUNNING')
                """);
    }
}
