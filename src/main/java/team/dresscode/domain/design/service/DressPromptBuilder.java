package team.dresscode.domain.design.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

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

    private static final String EDIT_SCENE = String.join(" ",
            "Edit the attached illustration of a white wedding dress on a faceless dress form mannequin.",
            "It must stay the same dress: keep its silhouette, fabric, neckline, sleeves, waistline, embellishment,",
            "length and every other detail exactly as drawn, and change only what the customer asks for below.",
            "Keep the mannequin, the plain pale pink background, the lighting, the framing and the illustration style unchanged.",
            "No props, no text, no logo, no real person and no human face.");

    /**
     * 기타 글로 치마 길이를 줄일 때의 기준. 적지 않으면 길이가 애매해지고, 짧은 치마 아래가 비어 드레스가 떠 보인다.
     * 다리가 있는 마네킹은 어색하게 그려져서, 긴 드레스와 같은 상체 마네킹에 원목 스탠드를 보이게 한다.
     * 다른 요청에 붙이면 긴 드레스에도 기둥이 보이므로 치마를 줄여 달라는 글로 보일 때만 붙인다(asksForShorterSkirt).
     */
    private static final String HEM_LENGTH = String.join(" ",
            "Only if the customer asks for a shorter skirt or hem, these rules override everything above,",
            "including the silhouette and the rule to keep the mannequin unchanged.",
            "Measure the hem along the distance from the shoulders down to the floor:",
            "short or mini (숏, 미니, 짧게) ends halfway down;",
            "knee length (무릎) ends two thirds of the way down;",
            "midi (미디, 종아리) ends three quarters of the way down.",
            "The shorter skirt must look designed at that length, not like a long dress that was cut off:",
            "balanced proportions, graceful volume and soft, evenly spaced folds,",
            "with a couture-finished hem that is smooth, level and neatly turned under, with a fine, crisp edge.",
            "A lace skirt ends in a delicate scalloped lace edge instead.",
            "Do not add other decoration to the hem unless the customer asks for it.",
            "The mannequin stays the same classic cream fabric dress form, with a small turned wooden finial on the neck cap,",
            "and has no legs, no feet and no shoes.",
            "Below the hem show only its stand, centered under the skirt: one slim, elegantly turned pole",
            "and a low tripod base with gently curved feet, all in warm natural light oak with a matte finish.",
            "No metal parts. The stand is refined and understated, like in a high-end bridal atelier,",
            "and rests on the floor with a soft shadow.",
            "Show everything from the finial to the whole base, with empty space around it.",
            "A request about sleeves or other parts is not about the skirt length.",
            "If the customer does not ask for a shorter skirt, the hem must reach the floor and hide the pole and base.");

    private static final String MERMAID = "a mermaid silhouette fitted through the hips and flaring below the knee";
    /** 무릎 아래에서 퍼진다고 적으면 짧게 해 달라고 해도 종아리까지 내려온다. */
    private static final String SHORT_MERMAID =
            "a short mermaid silhouette fitted through the hips, with a brief flounce flaring from the upper thigh";

    /** 그 자체로 짧은 치마 길이를 뜻하는 표현. "미니멀"은 길이가 아니다. */
    private static final Pattern HEM_WORDS = Pattern.compile(
            "무릎|종아리|허벅지|미니(?!멀)|미디|숏|쇼트|mini(?!mal)|midi|short|knee", Pattern.CASE_INSENSITIVE);
    /** 무엇을 줄이는지 함께 봐야 하는 표현. "기장을 길게"에 붙지 않게 길이만 뜻하는 말은 넣지 않는다. */
    private static final Pattern SHORTEN_WORDS = Pattern.compile("짧|줄여|줄이");
    private static final Pattern SKIRT_WORDS = Pattern.compile(
            "치마|스커트|드레스|밑단|기장|skirt|dress|\\bhem", Pattern.CASE_INSENSITIVE);
    private static final String OTHER_PART =
            "(?:소매|리본|베일|재킷|자켓|볼레로|케이프|장갑|어깨|허리|sleeves?|ribbon|bow|veil|jacket|bolero|cape|gloves?)";
    private static final Pattern OTHER_PARTS = Pattern.compile(OTHER_PART, Pattern.CASE_INSENSITIVE);
    /** "미니 리본", "소매를 짧게"처럼 다른 부분의 크기를 말한 구절. */
    private static final Pattern OTHER_PART_SIZE = Pattern.compile(
            "(?:숏|쇼트|미니|짧은|short|mini)\\s*" + OTHER_PART
                    + "|" + OTHER_PART + "\\s*(?:길이)?[를을은는도만]?\\s*(?:더|좀|조금)?\\s*(?:짧|줄여|줄이|숏|short)",
            Pattern.CASE_INSENSITIVE);

    /** "분류:코드"별 영어 표현. 여기에 없는 태그는 코드를 풀어서 쓴다. */
    private static final Map<String, String> PHRASES = Map.ofEntries(
            Map.entry("SILHOUETTE:A_LINE", "an A-line silhouette that flares gently from the waist"),
            Map.entry("SILHOUETTE:BALL_GOWN", "a ball gown silhouette with a full, voluminous skirt"),
            Map.entry("SILHOUETTE:MERMAID", MERMAID),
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
        var hasFreeText = freeText != null && !freeText.isBlank();
        var shortened = hasFreeText && asksForShorterSkirt(freeText);
        var features = new ArrayList<String>();
        for (var category : CATEGORY_ORDER) {
            tags.stream()
                    .filter(tag -> tag.categoryCode().equals(category))
                    .findFirst()
                    .ifPresent(tag -> features.add(phrase(tag)));
        }
        if (shortened) {
            features.replaceAll(feature -> feature.equals(MERMAID) ? SHORT_MERMAID : feature);
        }

        var prompt = new StringBuilder(FIXED_SCENE);
        if (!features.isEmpty()) {
            prompt.append(" The dress has ").append(String.join(", ", features)).append(".");
        }
        if (hasFreeText) {
            // 태그보다 뒤에 두고 "반드시 보이게"를 적어야 작은 장식 요청이 빠지지 않는다.
            prompt.append(" The customer also asked for this detail, written in Korean: \"")
                    .append(freeText.strip().replace("\"", "'")).append("\".")
                    .append(" This detail is required: draw it on the dress so that it is clearly visible,")
                    .append(" on the closest matching part of the dress if the exact part is missing.")
                    .append(" Apply it to the dress only and keep the mannequin, background and framing unchanged.");
            if (shortened) {
                prompt.append(" ").append(HEM_LENGTH);
            }
        }
        return prompt.toString();
    }

    /**
     * 이전 그림을 바탕으로 고칠 때의 프롬프트. 고른 속성은 이미 그림에 있으므로 다시 적지 않는다.
     * 적으면 앞서 글로 바꾼 부분(예: 짧게 줄인 치마)을 속성대로 되돌린다.
     */
    public String buildEdit(String freeText) {
        var prompt = new StringBuilder(EDIT_SCENE)
                .append(" The customer asked for this, written in Korean: \"")
                .append(freeText.strip().replace("\"", "'")).append("\".")
                .append(" Whatever part of this request the dress already shows stays as it is.")
                .append(" Draw the rest on the dress so that it is clearly visible,")
                .append(" on the closest matching part of the dress if the exact part is missing.");
        if (asksForShorterSkirt(freeText)) {
            prompt.append(" ").append(HEM_LENGTH);
        }
        return prompt.toString();
    }

    /** 소매나 리본처럼 다른 부분을 말한 글은 치마 이야기가 함께 있을 때만 치마를 줄인다. */
    private static boolean asksForShorterSkirt(String freeText) {
        var text = OTHER_PART_SIZE.matcher(freeText).replaceAll(" ");
        var mentionsShortLength = HEM_WORDS.matcher(text).find() || SHORTEN_WORDS.matcher(text).find();
        return mentionsShortLength
                && (!OTHER_PARTS.matcher(freeText).find() || SKIRT_WORDS.matcher(text).find());
    }

    private static String phrase(StyleTag tag) {
        var phrase = PHRASES.get(tag.categoryCode() + ":" + tag.code());
        return phrase != null ? phrase : tag.code().toLowerCase().replace('_', ' ');
    }
}
