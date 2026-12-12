package team.dresscode.domain.design.repository;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.MapKeyColumn;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "dress_designs")
public class DressDesign {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "design_id")
    private Long id;

    @Column(name = "user_id")
    private Long ownerUserId;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 20)
    private DesignKind kind;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "usage_type", length = 20)
    private DesignUsage usage;

    @Column(name = "free_text", length = 100)
    private String freeText;

    /** 이미지 파일의 저장 위치. 빌더 입력에는 없다. */
    @Column(name = "image_key", length = 512)
    private String imageKey;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    /** 분류 코드별로 고른 태그 ID. "모르겠음"인 분류는 들어 있지 않다. */
    @ElementCollection
    @CollectionTable(name = "design_tags", joinColumns = @JoinColumn(name = "design_id"))
    @MapKeyColumn(name = "category_code", length = 30)
    @Column(name = "tag_id", nullable = false)
    private Map<String, Long> tagIdsByCategory = new LinkedHashMap<>();

    protected DressDesign() {
    }

    private DressDesign(Long ownerUserId, DesignKind kind, DesignUsage usage,
            Map<String, Long> tagIdsByCategory, String freeText) {
        this.ownerUserId = ownerUserId;
        this.kind = kind;
        this.usage = usage;
        this.tagIdsByCategory.putAll(tagIdsByCategory);
        this.freeText = freeText;
        this.createdAt = Instant.now();
    }

    public static DressDesign builderInput(
            Long ownerUserId, DesignUsage usage, Map<String, Long> tagIdsByCategory, String freeText) {
        return new DressDesign(ownerUserId, DesignKind.BUILDER_INPUT, usage, tagIdsByCategory, freeText);
    }

    /** 생성된 이미지. 태그는 갖지 않고 작업의 입력 디자인에서 읽는다. */
    public static DressDesign generated(Long ownerUserId, DesignUsage usage, String imageKey) {
        var design = new DressDesign(ownerUserId, DesignKind.GENERATED, usage, Map.of(), null);
        design.imageKey = imageKey;
        return design;
    }

    public Long getId() {
        return id;
    }

    public Long getOwnerUserId() {
        return ownerUserId;
    }

    public DesignKind getKind() {
        return kind;
    }

    public DesignUsage getUsage() {
        return usage;
    }

    public String getFreeText() {
        return freeText;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Map<String, Long> getTagIdsByCategory() {
        return Map.copyOf(tagIdsByCategory);
    }

    public String getImageKey() {
        return imageKey;
    }
}
