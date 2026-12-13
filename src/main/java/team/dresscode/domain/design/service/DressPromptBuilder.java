package team.dresscode.domain.design.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;

/**
 * 빌더에서 고른 속성을 이미지 생성 프롬프트로 바꾼다.
 * 배경, 구도, 그림체는 항상 같은 문구를 써서 고른 속성만 달라지게 한다.
 */
@Component
public class DressPromptBuilder {
    /** 프롬프트에 쓰는 분류 순서. */
    private static final List<String> CATEGORY_ORDER =
            List.of("SILHOUETTE", "MATERIAL", "NECKLINE", "SHOULDER", "WAIST", "EMBELLISHMENT");

    private static final String FIXED_SCENE = String.join(" ",
            "A soft, calm fashion illustration of a single white wedding dress on a faceless dress form mannequin.",
            "Full-length front view, centered, the whole dress visible from top to hem.",
            "Plain pale pink studio background, even soft lighting, no props, no text, no logo.",
            "No real person and no human face.");

    /** "분류:코드"별 영어 표현. 여기에 없는 태그는 코드를 풀어서 쓴다. */
    private static final Map<String, String> PHRASES = Map.ofEntries(
            Map.entry("SILHOUETTE:A_LINE", "an A-line silhouette that flares gently from the waist"),
            Map.entry("SILHOUETTE:BALL_GOWN", "a ball gown silhouette with a full, voluminous skirt"),
            Map.entry("SILHOUETTE:MERMAID", "a mermaid silhouette fitted through the hips and flaring below the knee"),
            Map.entry("SILHOUETTE:SLIM", "a slim sheath silhouette that falls straight along the body"),
            Map.entry("SILHOUETTE:EMPIRE", "an empire silhouette with the skirt falling from just below the bust"),
            Map.entry("MATERIAL:SILK", "smooth silk fabric with a soft natural sheen"),
            Map.entry("MATERIAL:SATIN", "glossy satin fabric"),
            Map.entry("MATERIAL:LACE", "delicate lace fabric"),
            Map.entry("MATERIAL:TULLE", "light, airy tulle fabric"),
            Map.entry("MATERIAL:MIKADO", "structured mikado fabric with a subtle luster"),
            Map.entry("NECKLINE:SWEETHEART", "a sweetheart neckline"),
            Map.entry("NECKLINE:V_NECK", "a V-neckline"),
            Map.entry("NECKLINE:SQUARE_NECK", "a square neckline"),
            Map.entry("NECKLINE:BOAT_NECK", "a boat neckline"),
            Map.entry("NECKLINE:HIGH_NECK", "a high neckline"),
            Map.entry("SHOULDER:OFF_SHOULDER", "off-the-shoulder sleeves"),
            Map.entry("SHOULDER:STRAPLESS", "a strapless top with bare shoulders"),
            Map.entry("SHOULDER:STRAP", "thin shoulder straps"),
            Map.entry("SHOULDER:CAP_SLEEVE", "short cap sleeves"),
            Map.entry("SHOULDER:LONG_SLEEVE", "long sleeves"),
            Map.entry("WAIST:HIGH", "a high waistline"),
            Map.entry("WAIST:NATURAL", "a natural waistline"),
            Map.entry("WAIST:LOW", "a dropped low waistline"),
            Map.entry("WAIST:BASQUE", "a basque waistline that dips into a V at the front"),
            Map.entry("EMBELLISHMENT:NONE", "no embellishment, completely plain"),
            Map.entry("EMBELLISHMENT:SUBTLE", "subtle, minimal embellishment"),
            Map.entry("EMBELLISHMENT:MODERATE", "moderate embellishment with some beading"),
            Map.entry("EMBELLISHMENT:GLAMOROUS", "glamorous, heavy embellishment with sparkling beads"));

    /** 고르지 않은 분류는 프롬프트에 넣지 않는다. */
    public String build(List<StyleTag> tags, String freeText) {
        var features = new ArrayList<String>();
        for (var category : CATEGORY_ORDER) {
            tags.stream()
                    .filter(tag -> tag.categoryCode().equals(category))
                    .findFirst()
                    .ifPresent(tag -> features.add(phrase(tag)));
        }

        var prompt = new StringBuilder(FIXED_SCENE);
        if (!features.isEmpty()) {
            prompt.append(" The dress has ").append(String.join(", ", features)).append(".");
        }
        if (freeText != null && !freeText.isBlank()) {
            // 태그보다 뒤에 두고 "반드시 보이게"를 적어야 작은 장식 요청이 빠지지 않는다.
            prompt.append(" The customer also asked for this detail, written in Korean: \"")
                    .append(freeText.strip().replace("\"", "'")).append("\".")
                    .append(" This detail is required: draw it on the dress so that it is clearly visible,")
                    .append(" on the closest matching part of the dress if the exact part is missing.")
                    .append(" Apply it to the dress only and keep the mannequin, background and framing unchanged.");
        }
        return prompt.toString();
    }

    private static String phrase(StyleTag tag) {
        var phrase = PHRASES.get(tag.categoryCode() + ":" + tag.code());
        return phrase != null ? phrase : tag.code().toLowerCase().replace('_', ' ');
    }
}
