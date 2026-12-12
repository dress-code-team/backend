package team.dresscode.domain.design.service;

import java.util.Optional;

/** 태그 사전에서 빌더 선택지를 찾는다. */
public interface StyleTagReader {
    Optional<StyleTag> findById(Long tagId);
}
