package team.dresscode.domain.design.controller.dto;

import java.time.OffsetDateTime;
import java.time.ZoneId;

import io.swagger.v3.oas.annotations.media.Schema;
import team.dresscode.domain.design.repository.DesignKind;
import team.dresscode.domain.design.repository.JobStatus;
import team.dresscode.domain.design.service.ImageGenerationJobResult;

public record ImageGenerationJobResponse(Long jobId, JobStatus status, Long inputDesignId,
        @Schema(description = "SUCCEEDED일 때만 값이 있고 그 외에는 null", types = {"object", "null"},
                implementation = ResultDesign.class) ResultDesign resultDesign,
        @Schema(types = {"string", "null"}, description = "FAILED일 때만 값이 있다. "
                + "GENERATION_FAILED, CONTENT_REJECTED, NOT_CONFIGURED, INTERRUPTED") String errorCode,
        @Schema(types = {"string", "null"}, format = "date-time", description = "끝난 시각. 진행 중이면 null")
        OffsetDateTime finishedAt) {
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    public record ResultDesign(Long designId, DesignKind kind, String imageUrl) {
    }

    public static ImageGenerationJobResponse from(ImageGenerationJobResult job) {
        var result = job.resultDesign() == null ? null : new ResultDesign(
                job.resultDesign().designId(), job.resultDesign().kind(), job.resultDesign().imageUrl());
        var finishedAt = job.finishedAt() == null ? null : job.finishedAt().atZone(SEOUL).toOffsetDateTime();
        return new ImageGenerationJobResponse(job.jobId(), job.status(), job.inputDesignId(),
                result, job.errorCode(), finishedAt);
    }
}
