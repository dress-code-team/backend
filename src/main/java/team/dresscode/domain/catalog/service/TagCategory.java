package team.dresscode.domain.catalog.service;

/** 빌더의 여섯 분류. 선언 순서가 응답 순서다. */
public enum TagCategory {
    SILHOUETTE("전체 스타일", "드레스 전체 모양이에요"),
    MATERIAL("소재", null),
    NECKLINE("목선", null),
    SHOULDER("어깨", null),
    WAIST("허리", null),
    EMBELLISHMENT("장식", null);

    private final String label;
    /** 문구가 확정되지 않은 분류는 null이다. */
    private final String description;

    TagCategory(String label, String description) {
        this.label = label;
        this.description = description;
    }

    public String label() {
        return label;
    }

    public String description() {
        return description;
    }
}
