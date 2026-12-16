package team.dresscode.domain.design.service;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 디자인 태그가 태그 사전에 있는 (분류, 태그)만 가리키는지 확인한다(V16). */
@SpringBootTest
@Transactional
class DesignTagForeignKeyTest {
    @Autowired JdbcTemplate db;

    private long newDesign() {
        var keys = new GeneratedKeyHolder();
        db.update(connection -> connection.prepareStatement(
                "INSERT INTO dress_designs (kind) VALUES ('BUILDER_INPUT')",
                java.sql.Statement.RETURN_GENERATED_KEYS), keys);
        return keys.getKey().longValue();
    }

    private int tag(long designId, String category, long tagId) {
        return db.update("INSERT INTO design_tags (design_id, category_code, tag_id) VALUES (?, ?, ?)",
                designId, category, tagId);
    }

    @Test
    void acceptsOnlyTagsOfTheSameCategoryInTheDictionary() {
        var silhouette = db.queryForObject(
                "SELECT MIN(tag_id) FROM style_tags WHERE category_code = 'SILHOUETTE'", Long.class);
        long designId = newDesign();

        // 사전에 없는 태그와, 사전에는 있지만 분류가 다른 태그는 저장되지 않는다.
        assertThatThrownBy(() -> tag(designId, "SILHOUETTE", 999_999L))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> tag(designId, "NECKLINE", silhouette))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThat(tag(designId, "SILHOUETTE", silhouette)).isEqualTo(1);
    }

    @Test
    void keepsDictionaryTagsThatDesignsUse() {
        var silhouette = db.queryForObject(
                "SELECT MIN(tag_id) FROM style_tags WHERE category_code = 'SILHOUETTE'", Long.class);
        long designId = newDesign();
        tag(designId, "SILHOUETTE", silhouette);

        assertThatThrownBy(() -> db.update("DELETE FROM style_tags WHERE tag_id = ?", silhouette))
                .isInstanceOf(DataIntegrityViolationException.class);
        // 디자인을 지우면 태그 연결은 기존처럼 함께 지워진다.
        db.update("DELETE FROM dress_designs WHERE design_id = ?", designId);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM design_tags WHERE design_id = ?", Integer.class, designId))
                .isZero();
    }
}
