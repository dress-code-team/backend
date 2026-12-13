package team.dresscode.domain.design.service;

import java.util.Map;

import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import team.dresscode.domain.design.repository.DesignUsage;
import team.dresscode.domain.design.repository.DressDesignRepository;
import team.dresscode.domain.design.repository.ImageGenerationJobRepository;

/**
 * 사용자의 기본 시안. 가장 최근에 성공한 BASE 생성 작업이 기준이다.
 * 다시 만들기가 실패하거나 진행 중이면 직전 성공본이 그대로 기본 시안이다.
 */
@Component
public class LatestBaseDesign implements LatestBaseDesignTags {
    private final ImageGenerationJobRepository jobs;
    private final DressDesignRepository designs;

    LatestBaseDesign(ImageGenerationJobRepository jobs, DressDesignRepository designs) {
        this.jobs = jobs;
        this.designs = designs;
    }

    /** 기본 시안을 만들 때 고른 태그. 기본 시안이 없으면 빈 값이다. */
    @Override
    @Transactional(readOnly = true)
    public Map<String, Long> forUser(long userId) {
        return jobs.findLatestSucceeded(userId, DesignUsage.BASE, Limit.of(1)).stream()
                .findFirst()
                .flatMap(job -> designs.findById(job.getInputDesignId()))
                .map(input -> Map.copyOf(input.getTagIdsByCategory()))
                .orElse(Map.of());
    }

    /** 성공한 기본 시안이 하나라도 있는지. 로그인 응답과 내 정보의 hasBaseDesign 기준이다. */
    @Transactional(readOnly = true)
    public boolean existsForUser(long userId) {
        return !jobs.findLatestSucceeded(userId, DesignUsage.BASE, Limit.of(1)).isEmpty();
    }
}
