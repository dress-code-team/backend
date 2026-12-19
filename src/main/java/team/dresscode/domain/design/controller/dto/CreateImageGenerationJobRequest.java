package team.dresscode.domain.design.controller.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CreateImageGenerationJobRequest(
        @Schema(description = "빌더 입력 저장으로 받은 디자인 ID")
        @NotNull(message = "inputDesignId는 필수입니다.") Long inputDesignId,
        @Schema(description = "중복 요청을 막는 키. 버튼을 누를 때마다 새로 만든다 (UUID 권장)", maxLength = 100)
        @NotBlank(message = "requestKey는 필수입니다.")
        @Size(max = 100, message = "requestKey는 100자 이내여야 합니다.") String requestKey,
        @Schema(types = {"integer", "null"},
                description = "바탕으로 삼을 내 생성 이미지의 디자인 ID. 보내면 그 그림에서 기타 글로 요청한 부분만 고친다. "
                        + "없거나 기타 글이 비어 있으면 새로 그린다")
        Long baseDesignId) {
}
