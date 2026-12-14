package team.dresscode.domain.design.service;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;
import team.dresscode.common.storage.ImageStorage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 시드 마이그레이션(V11)이 넣은 기본 이미지를 확인한다. */
@SpringBootTest
class CuratedDesignSeedTest {
    @Autowired WebApplicationContext context;
    @Autowired JdbcTemplate db;
    @Autowired StyleTagReader tags;
    @Autowired ImageStorage storage;
    MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    private List<String> imageKeys() {
        return db.queryForList("""
                SELECT image_key FROM dress_designs
                WHERE kind = 'CURATED' AND image_key LIKE 'designs/curated/%' ORDER BY image_key
                """, String.class);
    }

    @Test
    void seedsTwentyFourOwnerlessDesignsWithOneTagPerCategory() {
        assertThat(imageKeys()).hasSize(24).doesNotHaveDuplicates();
        assertThat(db.queryForObject("""
                SELECT COUNT(*) FROM dress_designs
                WHERE kind = 'CURATED' AND (user_id IS NOT NULL OR usage_type IS NOT NULL OR image_key IS NULL)
                """, Integer.class)).isZero();
        // 여섯 분류를 모두 가진 이미지가 24장이고, 태그 조합이 같은 이미지는 없다.
        var combinations = db.queryForList("""
                SELECT GROUP_CONCAT(tag.tag_id ORDER BY tag.tag_id) FROM dress_designs design
                JOIN design_tags tag ON tag.design_id = design.design_id
                WHERE design.kind = 'CURATED' AND design.image_key LIKE 'designs/curated/%'
                GROUP BY design.design_id HAVING COUNT(*) = 6
                """, String.class);
        assertThat(combinations).hasSize(24).doesNotHaveDuplicates();
    }

    @Test
    void everyTagBelongsToItsCategoryAndChoicesAreSpreadEvenly() {
        var rows = db.queryForList("""
                SELECT tag.category_code, tag.tag_id, COUNT(*) AS images FROM dress_designs design
                JOIN design_tags tag ON tag.design_id = design.design_id
                WHERE design.kind = 'CURATED' AND design.image_key LIKE 'designs/curated/%'
                GROUP BY tag.category_code, tag.tag_id
                """);
        // 28개 선택지가 모두 쓰이고, 선택지마다 4~6장이다.
        assertThat(rows).hasSize(28);
        for (var row : rows) {
            var tag = tags.findById(((Number) row.get("tag_id")).longValue()).orElseThrow();
            assertThat(tag.categoryCode()).isEqualTo(row.get("category_code"));
            assertThat(((Number) row.get("images")).intValue()).isBetween(4, 6);
        }
    }

    private void runSeedAgain() {
        new ResourceDatabasePopulator(new ClassPathResource("db/migration/V11__seed_curated_designs.sql"))
                .execute(db.getDataSource());
    }

    private int seededTagCount() {
        return db.queryForObject("""
                SELECT COUNT(*) FROM design_tags tag JOIN dress_designs design ON design.design_id = tag.design_id
                WHERE design.kind = 'CURATED' AND design.image_key LIKE 'designs/curated/%'
                """, Integer.class);
    }

    @Test
    @Transactional
    void runningTheSeedAgainAddsNothingAndRestoresOnlyWhatIsMissing() {
        var designIds = db.queryForList(
                "SELECT design_id FROM dress_designs WHERE image_key LIKE 'designs/curated/%' ORDER BY design_id",
                Long.class);

        runSeedAgain();
        runSeedAgain();

        assertThat(imageKeys()).hasSize(24).doesNotHaveDuplicates();
        assertThat(seededTagCount()).isEqualTo(144);
        assertThat(db.queryForList(
                "SELECT design_id FROM dress_designs WHERE image_key LIKE 'designs/curated/%' ORDER BY design_id",
                Long.class)).isEqualTo(designIds);

        // 이미지 한 장과 다른 이미지의 태그 하나가 빠진 상태에서 다시 실행하면 빠진 것만 채운다.
        db.update("DELETE FROM design_tags WHERE design_id = ?", designIds.get(0));
        db.update("DELETE FROM dress_designs WHERE design_id = ?", designIds.get(0));
        db.update("DELETE FROM design_tags WHERE design_id = ? AND category_code = 'WAIST'", designIds.get(1));

        runSeedAgain();

        assertThat(imageKeys()).hasSize(24).doesNotHaveDuplicates();
        assertThat(seededTagCount()).isEqualTo(144);
    }

    @Test
    void everySeededImageOpensWithoutLogin() throws Exception {
        for (var key : imageKeys()) {
            assertThat(storage.urlOf(key)).endsWith("/files/" + key);
            mvc.perform(get("/files/" + key))
                    .andExpect(status().isOk())
                    .andExpect(content().contentType("image/webp"));
        }
        mvc.perform(get("/files/designs/curated/none.webp")).andExpect(status().isNotFound());
    }
}
