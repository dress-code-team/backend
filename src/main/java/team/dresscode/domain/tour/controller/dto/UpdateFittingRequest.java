package team.dresscode.domain.tour.controller.dto;

import java.math.BigDecimal;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.*;
import org.hibernate.validator.constraints.CodePointLength;

@Schema(description = "생략한 값은 유지합니다. 태그·사진은 전체 목록을 보내며 []로 비웁니다. 선택 글과 참고 이미지는 null로 지웁니다.")
public class UpdateFittingRequest {
    @CodePointLength(min = 1, max = 100, message = "샵 이름은 1~100자로 입력해 주세요.")
    @Schema(minLength = 1, maxLength = 100)
    public String shopName;

    @JsonSetter(nulls = Nulls.FAIL)
    @Min(value = 1, message = "별점은 1부터 5까지의 정수로 입력해 주세요.")
    @Max(value = 5, message = "별점은 1부터 5까지의 정수로 입력해 주세요.")
    @Digits(integer = 1, fraction = 0, message = "별점은 1부터 5까지의 정수로 입력해 주세요.")
    @Schema(types = "integer", minimum = "1", maximum = "5")
    public BigDecimal rating;

    @JsonSetter(nulls = Nulls.FAIL)
    public List<Long> tagIds;

    @JsonSetter(nulls = Nulls.FAIL)
    public List<@NotNull(message = "사진 ID를 입력해 주세요.") @Positive(message = "사진 ID는 양수여야 합니다.") Long> photoMediaIds;

    @CodePointLength(max = 100, message = "기타 글은 100자 이내로 입력해 주세요.")
    @Schema(maxLength = 100, types = {"string", "null"})
    public String freeText;

    @CodePointLength(max = 2000, message = "좋았던 점은 2000자 이내로 입력해 주세요.")
    @Schema(maxLength = 2000, types = {"string", "null"}, description = "빈 문자열이나 공백만 입력하면 평가를 지웁니다.")
    public String likedText;

    @CodePointLength(max = 2000, message = "싫었던 점은 2000자 이내로 입력해 주세요.")
    @Schema(maxLength = 2000, types = {"string", "null"}, description = "빈 문자열이나 공백만 입력하면 평가를 지웁니다.")
    public String dislikedText;

    @Schema(types = {"integer", "null"}, format = "int64")
    public Long designId;

    private boolean freeProvided, likedProvided, dislikedProvided, designProvided;

    @JsonSetter(nulls = Nulls.FAIL)
    public void setShopName(String value) {
        shopName = value.strip();
    }

    public void setFreeText(String value) {
        freeProvided = true;
        freeText = value == null || value.isBlank() ? null : value.strip();
    }

    public void setLikedText(String value) {
        likedProvided = true;
        likedText = value == null || value.isBlank() ? null : value;
    }

    public void setDislikedText(String value) {
        dislikedProvided = true;
        dislikedText = value == null || value.isBlank() ? null : value;
    }

    public void setDesignId(Long value) {
        designProvided = true;
        designId = value;
    }

    public boolean hasFreeText() { return freeProvided; }
    public boolean hasLikedText() { return likedProvided; }
    public boolean hasDislikedText() { return dislikedProvided; }
    public boolean hasDesignId() { return designProvided; }

    public boolean empty() {
        return shopName == null && rating == null && tagIds == null && photoMediaIds == null
                && !freeProvided && !likedProvided && !dislikedProvided && !designProvided;
    }
}
