package team.dresscode.domain.design.service;

import java.time.Duration;
import java.time.Instant;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import team.dresscode.common.response.ApiException;
import team.dresscode.domain.design.repository.ImageGenerationJobRepository;

/**
 * 한 회원이 만들 수 있는 기본 시안(BASE)의 수. 처음 만드는 한 번과 수정을 합친 값이다.
 * 성공한 작업과 만드는 중인 작업을 센다. 실패한 작업과 피팅 이미지는 세지 않는다.
 * BASE 작업은 회원이 탈퇴할 때만 지워지므로 작업 수가 곧 쓴 횟수다.
 */
@Component
class BaseGenerationLimit {
    private final ImageGenerationJobRepository jobs;
    private final int limit;
    private final Duration stuckAfter;

    BaseGenerationLimit(ImageGenerationJobRepository jobs, @Value("${image-generation.base-limit}") int limit,
            @Value("${image-generation.stuck-after}") Duration stuckAfter) {
        this.jobs = jobs;
        this.limit = limit;
        this.stuckAfter = stuckAfter;
    }

    /** 앞으로 더 만들 수 있는 횟수. */
    int remaining(Long userId) {
        // 오래 멈춘 작업은 곧 실패로 바뀔 작업이라 세지 않는다.
        var used = jobs.countBaseInUse(userId, Instant.now().minus(stuckAfter));
        return (int) Math.max(0, limit - used);
    }

    /** 다 썼으면 429 DESIGN429. 동시에 온 요청이 함께 통과하지 않게 회원 행을 잠근 뒤 불러야 한다. */
    void check(Long userId) {
        if (remaining(userId) == 0) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "DESIGN429", "기본 시안을 만들 수 있는 횟수를 모두 썼습니다.");
        }
    }
}
