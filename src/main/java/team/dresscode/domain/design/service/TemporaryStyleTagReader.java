package team.dresscode.domain.design.service;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;

/**
 * 임시 구현. 태그 사전(style_tags)이 들어오기 전까지 빌더 선택지 28개를 코드로 갖고 있다.
 * 태그 ID와 코드는 임시 값이므로 태그 사전이 추가되면 그 값을 읽는 구현으로 바꾼다.
 */
@Component
class TemporaryStyleTagReader implements StyleTagReader {
    private static final Map<Long, StyleTag> TAGS = List.of(
            new StyleTag(11L, "SILHOUETTE", "A_LINE", "A라인"),
            new StyleTag(12L, "SILHOUETTE", "BALL_GOWN", "벨라인"),
            new StyleTag(13L, "SILHOUETTE", "MERMAID", "머메이드"),
            new StyleTag(14L, "SILHOUETTE", "SLIM", "슬림"),
            new StyleTag(15L, "SILHOUETTE", "EMPIRE", "엠파이어"),
            new StyleTag(21L, "MATERIAL", "SILK", "실크"),
            new StyleTag(22L, "MATERIAL", "SATIN", "새틴"),
            new StyleTag(23L, "MATERIAL", "LACE", "레이스"),
            new StyleTag(24L, "MATERIAL", "TULLE", "튤"),
            new StyleTag(25L, "MATERIAL", "MIKADO", "미카도"),
            new StyleTag(31L, "NECKLINE", "SWEETHEART", "하트넥"),
            new StyleTag(32L, "NECKLINE", "V_NECK", "브이넥"),
            new StyleTag(33L, "NECKLINE", "SQUARE_NECK", "스퀘어넥"),
            new StyleTag(34L, "NECKLINE", "BOAT_NECK", "보트넥"),
            new StyleTag(35L, "NECKLINE", "HIGH_NECK", "하이넥"),
            new StyleTag(41L, "SHOULDER", "OFF_SHOULDER", "오프숄더"),
            new StyleTag(42L, "SHOULDER", "STRAPLESS", "튜브탑"),
            new StyleTag(43L, "SHOULDER", "STRAP", "끈"),
            new StyleTag(44L, "SHOULDER", "CAP_SLEEVE", "캡소매"),
            new StyleTag(45L, "SHOULDER", "LONG_SLEEVE", "긴소매"),
            new StyleTag(51L, "WAIST", "HIGH", "하이"),
            new StyleTag(52L, "WAIST", "NATURAL", "내추럴"),
            new StyleTag(53L, "WAIST", "LOW", "로우"),
            new StyleTag(54L, "WAIST", "BASQUE", "바스크"),
            new StyleTag(61L, "EMBELLISHMENT", "NONE", "없음"),
            new StyleTag(62L, "EMBELLISHMENT", "SUBTLE", "은은하게"),
            new StyleTag(63L, "EMBELLISHMENT", "MODERATE", "보통"),
            new StyleTag(64L, "EMBELLISHMENT", "GLAMOROUS", "화려하게")
    ).stream().collect(Collectors.toUnmodifiableMap(StyleTag::tagId, Function.identity()));

    @Override
    public Optional<StyleTag> findById(Long tagId) {
        return Optional.ofNullable(TAGS.get(tagId));
    }
}
