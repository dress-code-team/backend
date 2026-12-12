package team.dresscode.domain.design.service;

import java.util.List;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class DressPromptBuilderTest {
    private final DressPromptBuilder builder = new DressPromptBuilder();

    private static final StyleTag A_LINE = new StyleTag(11L, "SILHOUETTE", "A_LINE", "A라인");
    private static final StyleTag MERMAID = new StyleTag(13L, "SILHOUETTE", "MERMAID", "머메이드");
    private static final StyleTag LACE = new StyleTag(23L, "MATERIAL", "LACE", "레이스");

    @Test
    void includesOnlyChosenCategories() {
        var prompt = builder.build(List.of(LACE, A_LINE), null);

        assertThat(prompt).contains("A-line silhouette", "lace fabric");
        assertThat(prompt).doesNotContain("neckline", "sleeves", "waistline", "embellishment");
        // 고른 순서와 상관없이 분류 순서대로 쓴다.
        assertThat(prompt.indexOf("A-line")).isLessThan(prompt.indexOf("lace"));
    }

    @Test
    void changingOneTagKeepsTheRestOfThePrompt() {
        var first = builder.build(List.of(A_LINE, LACE), null);
        var second = builder.build(List.of(MERMAID, LACE), null);

        assertThat(second).isEqualTo(first.replace(
                "an A-line silhouette that flares gently from the waist",
                "a mermaid silhouette fitted through the hips and flaring below the knee"));
    }

    @Test
    void alwaysFixesBackgroundCompositionAndNoFace() {
        var prompt = builder.build(List.of(), "허리에 리본");

        assertThat(prompt).contains("pale pink", "front view", "mannequin", "no human face", "허리에 리본");
        assertThat(prompt).doesNotContain("The dress has");
    }

    @Test
    void fallsBackToCodeForUnknownTag() {
        var prompt = builder.build(List.of(new StyleTag(99L, "MATERIAL", "CREPE_SILK", "크레이프")), null);

        assertThat(prompt).contains("crepe silk");
    }
}
