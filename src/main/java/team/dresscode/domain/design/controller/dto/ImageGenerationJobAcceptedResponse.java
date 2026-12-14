package team.dresscode.domain.design.controller.dto;

import team.dresscode.domain.design.repository.JobStatus;
import team.dresscode.domain.design.service.ImageGenerationJobResult;

public record ImageGenerationJobAcceptedResponse(Long jobId, JobStatus status, Long inputDesignId) {
    public static ImageGenerationJobAcceptedResponse from(ImageGenerationJobResult job) {
        return new ImageGenerationJobAcceptedResponse(job.jobId(), job.status(), job.inputDesignId());
    }
}
