package team.dresscode.domain.tour.controller.dto;

import java.math.BigDecimal;
import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.*;
import org.hibernate.validator.constraints.CodePointLength;

public record CreateFittingRequest(
        @NotBlank(message = "샵 이름을 입력해 주세요.")
        @CodePointLength(max = SHOP_NAME_LIMIT, message = "샵 이름은 {max}자 이내로 입력해 주세요.")
        @Schema(maxLength = SHOP_NAME_LIMIT) String shopName,
        List<Long> tagIds,
        @CodePointLength(max = FREE_TEXT_LIMIT, message = "기타 글은 {max}자 이내로 입력해 주세요.")
        @Schema(maxLength = FREE_TEXT_LIMIT) String freeText,
        @NotNull(message = "별점을 입력해 주세요.")
        @Min(value = 1, message = "별점은 1부터 5까지의 정수로 입력해 주세요.")
        @Max(value = 5, message = "별점은 1부터 5까지의 정수로 입력해 주세요.")
        @Digits(integer = 1, fraction = 0, message = "별점은 1부터 5까지의 정수로 입력해 주세요.")
        @Schema(types = "integer", minimum = "1", maximum = "5") BigDecimal rating,
        @CodePointLength(max = REVIEW_TEXT_LIMIT, message = "좋았던 점은 {max}자 이내로 입력해 주세요.")
        @Schema(maxLength = REVIEW_TEXT_LIMIT, description = "빈 문자열이나 공백만 입력하면 null로 저장합니다.") String likedText,
        @CodePointLength(max = REVIEW_TEXT_LIMIT, message = "싫었던 점은 {max}자 이내로 입력해 주세요.")
        @Schema(maxLength = REVIEW_TEXT_LIMIT, description = "빈 문자열이나 공백만 입력하면 null로 저장합니다.") String dislikedText,
        Long designId,
        List<@NotNull(message = "사진 ID를 입력해 주세요.") @Positive(message = "사진 ID는 양수여야 합니다.") Long> photoMediaIds) {
    private static final int SHOP_NAME_LIMIT = 100;
    private static final int FREE_TEXT_LIMIT = 100;
    private static final int REVIEW_TEXT_LIMIT = 2_000;

    public CreateFittingRequest {
        shopName = shopName == null ? null : shopName.strip();
        freeText = freeText == null || freeText.isBlank() ? null : freeText.strip();
        likedText = likedText == null || likedText.isBlank() ? null : likedText;
        dislikedText = dislikedText == null || dislikedText.isBlank() ? null : dislikedText;
    }
}
