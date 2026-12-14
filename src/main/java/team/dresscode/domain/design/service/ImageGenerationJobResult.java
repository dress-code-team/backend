package team.dresscode.domain.design.service;

import java.time.Instant;

import team.dresscode.domain.design.repository.DesignKind;
import team.dresscode.domain.design.repository.JobStatus;

/** 이미지 생성 작업의 현재 상태. resultDesign은 성공했을 때만 있다. */
public record ImageGenerationJobResult(Long jobId, JobStatus status, Long inputDesignId,
        ResultDesign resultDesign, String errorCode, Instant finishedAt) {
    public record ResultDesign(Long designId, DesignKind kind, String imageUrl) {
    }
}
