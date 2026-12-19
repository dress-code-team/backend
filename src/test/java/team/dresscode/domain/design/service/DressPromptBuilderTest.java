package team.dresscode.domain.design.service;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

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

    @ParameterizedTest
    @ValueSource(strings = {"치마를 무릎길이 정도로 줄여줘", "숏기장으로", "기장을 줄여 주세요", "미니 드레스로 만들어 주세요", "짧게 해 주세요",
            "소매와 치마를 짧게 해 주세요", "미니 리본을 달고 치마는 무릎길이로", "Mini dress", "short skirt with short sleeves"})
    void explainsHemLengthAndStandForShorterSkirt(String freeText) {
        assertThat(builder.build(List.of(MERMAID), freeText))
                .contains("halfway down", "two thirds of the way down", "couture-finished hem", "no legs", "light oak")
                .doesNotContain("flaring below the knee");
    }

    @ParameterizedTest
    @ValueSource(strings = {" ", "허리에 리본을 달아 주세요", "소매를 짧게 해 주세요", "미니멀한 느낌으로", "기장을 길게 해 주세요",
            "치마에 레이스를 넣어 주세요", "short sleeve", "short jacket", "허리에 미니 리본을 달아 주세요", "숏 베일을 씌워 주세요",
            "드레스 소매를 조금 짧게 해 주세요", "드레스에 미니 리본을 달아 주세요", "무릎까지 오는 베일"})
    void leavesOutHemLengthForOtherRequests(String freeText) {
        assertThat(builder.build(List.of(MERMAID), freeText)).contains("flaring below the knee")
                .doesNotContain("way down", "light oak");
    }

    @Test
    void editPromptKeepsTheDressAndCarriesOnlyTheRequest() {
        var prompt = new DressPromptBuilder().buildEdit(" 허리에 \"리본\" 추가 ");

        assertThat(prompt).startsWith("Edit the attached illustration");
        assertThat(prompt).contains("change only what the customer asks");
        assertThat(prompt).contains("\"허리에 '리본' 추가\"");
        assertThat(prompt).doesNotContain("Measure the hem");
    }

    @Test
    void editPromptAddsHemRulesForShorterSkirt() {
        assertThat(new DressPromptBuilder().buildEdit("치마를 무릎길이로 줄여줘")).contains("Measure the hem");
    }
}
