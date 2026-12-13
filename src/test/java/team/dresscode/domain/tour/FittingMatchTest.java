package team.dresscode.domain.tour;

import java.util.Map;

import org.junit.jupiter.api.Test;
import team.dresscode.domain.tour.service.FittingMatch;

import static org.assertj.core.api.Assertions.assertThat;

class FittingMatchTest {
    @Test
    void roundsFiveOfSixTo83Percent() {
        var base = Map.of("SILHOUETTE", 11L, "MATERIAL", 21L, "NECKLINE", 31L,
                "SHOULDER", 41L, "WAIST", 51L, "EMBELLISHMENT", 61L);
        var fitting = Map.of("SILHOUETTE", 11L, "MATERIAL", 21L, "NECKLINE", 31L,
                "SHOULDER", 41L, "WAIST", 51L, "EMBELLISHMENT", 62L);
        var match = FittingMatch.compare(base, fitting);
        assertThat(match).isEqualTo(new FittingMatch(5, 6));
        assertThat(match.percent()).isEqualTo(83);
    }

    @Test
    void countsOnlySharedCategoriesAndDistinguishesZeroFromNoComparison() {
        var fitting = Map.of("SILHOUETTE", 12L, "WAIST", 51L);
        var mismatch = FittingMatch.compare(Map.of("SILHOUETTE", 11L), fitting);
        assertThat(mismatch).isEqualTo(new FittingMatch(0, 1));
        assertThat(mismatch.percent()).isZero();
        var disjoint = FittingMatch.compare(Map.of("MATERIAL", 21L), fitting);
        assertThat(disjoint).isEqualTo(new FittingMatch(0, 0));
        assertThat(disjoint.percent()).isNull();
    }
}
