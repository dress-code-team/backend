package team.dresscode.domain.catalog.service;

import java.util.Optional;

import org.springframework.stereotype.Component;

import team.dresscode.domain.catalog.repository.StyleTagRepository;
import team.dresscode.domain.design.service.StyleTag;
import team.dresscode.domain.design.service.StyleTagReader;

/** 디자인·피팅 저장과 이미지 생성이 태그 사전 조회와 같은 데이터를 읽게 한다. */
@Component
class DictionaryStyleTagReader implements StyleTagReader {
    private final StyleTagRepository styleTags;

    DictionaryStyleTagReader(StyleTagRepository styleTags) {
        this.styleTags = styleTags;
    }

    @Override
    public Optional<StyleTag> findById(Long tagId) {
        return styleTags.findById(tagId)
                .map(row -> new StyleTag(row.tagId(), row.categoryCode(), row.code(), row.label()));
    }
}
