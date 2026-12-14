package team.dresscode.domain.design.service;

import java.util.List;
import java.util.Map;
import java.util.Random;

import org.junit.jupiter.api.Test;
import team.dresscode.domain.design.repository.DesignUsage;
import team.dresscode.domain.design.repository.DressDesign;

import static org.assertj.core.api.Assertions.assertThat;

class CuratedDesignSelectorTest {
    private static DressDesign design(long silhouette, long material) {
        return DressDesign.builderInput(null, DesignUsage.BASE,
                Map.of("SILHOUETTE", silhouette, "MATERIAL", material), null);
    }

    @Test
    void picksTheLeastOverlappingDesignNext() {
        var first = design(11, 21);
        var sameAsFirst = design(11, 21);
        var halfOverlap = design(11, 22);
        var different = design(12, 23);
        var candidates = List.of(first, sameAsFirst, halfOverlap, different);
        // 소재만 같은 것보다 전체 스타일이 같은 것을 더 크게 겹친 것으로 본다.
        var sameMaterial = design(13, 21);
        for (int seed = 0; seed < 50; seed++) {
            assertThat(CuratedDesignSelector.select(List.of(first, sameAsFirst, halfOverlap, sameMaterial), 2,
                    new Random(seed))).contains(sameMaterial);
        }

        for (int seed = 0; seed < 50; seed++) {
            var selected = CuratedDesignSelector.select(candidates, 2, new Random(seed));
            // 무엇을 먼저 고르든 두 번째는 태그가 하나도 겹치지 않는 이미지다.
            assertThat(selected).hasSize(2).doesNotHaveDuplicates();
            assertThat(selected.get(0).getTagIdsByCategory().values())
                    .doesNotContainAnyElementsOf(selected.get(1).getTagIdsByCategory().values());
        }
    }

    @Test
    void variesBetweenCalls() {
        var candidates = List.of(design(11, 21), design(12, 22), design(13, 23), design(14, 24), design(15, 25));

        var firstPicks = new java.util.HashSet<DressDesign>();
        for (int seed = 0; seed < 50; seed++) {
            firstPicks.add(CuratedDesignSelector.select(candidates, 1, new Random(seed)).get(0));
        }
        assertThat(firstPicks).hasSizeGreaterThan(1);
    }

    @Test
    void returnsWhatExistsWhenThereAreFewerThanLimit() {
        var candidates = List.of(design(11, 21), design(12, 22));

        assertThat(CuratedDesignSelector.select(candidates, 5, new Random(1)))
                .containsExactlyInAnyOrderElementsOf(candidates);
        assertThat(CuratedDesignSelector.select(List.of(), 5, new Random(1))).isEmpty();
    }
}
