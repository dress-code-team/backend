package team.dresscode.domain.design.service;

import java.util.Map;

/** 사용자에게 가장 최근에 성공한 BASE 생성 작업의 입력 태그를 분류별로 반환한다. */
@FunctionalInterface
public interface LatestBaseDesignTags {
    Map<String, Long> forUser(long userId);
}
