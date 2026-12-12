package team.dresscode.domain.catalog.repository;

import java.util.List;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class StyleTagRepository {
    private final JdbcTemplate db;

    StyleTagRepository(JdbcTemplate db) {
        this.db = db;
    }

    public record Row(long tagId, String categoryCode, String code, String label, String help) {}

    public List<Row> findAll() {
        return db.query("SELECT tag_id, category_code, code, label, help FROM style_tags ORDER BY tag_id",
                (row, i) -> new Row(row.getLong("tag_id"), row.getString("category_code"), row.getString("code"),
                        row.getString("label"), row.getString("help")));
    }
}
