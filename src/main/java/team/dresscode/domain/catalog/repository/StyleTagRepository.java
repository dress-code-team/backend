package team.dresscode.domain.catalog.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

@Repository
public class StyleTagRepository {
    private final JdbcTemplate db;

    StyleTagRepository(JdbcTemplate db) {
        this.db = db;
    }

    public record Row(long tagId, String categoryCode, String code, String label, String help) {}

    private static final String SELECT = "SELECT tag_id, category_code, code, label, help FROM style_tags";
    private static final RowMapper<Row> ROW = (row, i) -> new Row(row.getLong("tag_id"),
            row.getString("category_code"), row.getString("code"), row.getString("label"), row.getString("help"));

    public List<Row> findAll() {
        return db.query(SELECT + " ORDER BY tag_id", ROW);
    }

    public Optional<Row> findById(long tagId) {
        return db.query(SELECT + " WHERE tag_id = ?", ROW, tagId).stream().findFirst();
    }
}
