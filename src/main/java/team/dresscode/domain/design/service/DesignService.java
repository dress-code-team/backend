package team.dresscode.domain.design.service;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import team.dresscode.common.response.ApiException;
import team.dresscode.common.response.ErrorCode;
import team.dresscode.domain.design.repository.DesignUsage;
import team.dresscode.domain.design.repository.DressDesign;
import team.dresscode.domain.design.repository.DressDesignRepository;
import team.dresscode.domain.member.service.MemberLock;

@Service
public class DesignService {
    private static final int MAX_FREE_TEXT_LENGTH = 100;

    private final DressDesignRepository designs;
    private final StyleTagReader styleTags;
    private final MemberLock members;

    public DesignService(DressDesignRepository designs, StyleTagReader styleTags, MemberLock members) {
        this.designs = designs;
        this.styleTags = styleTags;
        this.members = members;
    }

    /** 빌더에서 고른 속성과 기타 글을 저장한다. 탈퇴가 먼저 끝났으면 저장하지 않고 401 AUTH4012를 낸다. */
    @Transactional
    public DesignResult saveBuilderInput(Long userId, DesignUsage usage, List<Long> tagIds, String freeText) {
        if (!members.hold(userId)) {
            throw new ApiException(ErrorCode.AUTH4012);
        }
        var text = freeText == null || freeText.isBlank() ? null : freeText.strip();
        // 이모지처럼 두 칸을 차지하는 글자도 한 글자로 센다.
        if (text != null && text.codePointCount(0, text.length()) > MAX_FREE_TEXT_LENGTH) {
            throw ApiException.badRequest("기타 글은 100자 이내로 입력해야 합니다.");
        }
        var tags = resolveTags(tagIds == null ? List.of() : tagIds);
        if (tags.isEmpty() && text == null) {
            throw ApiException.badRequest("속성을 하나 이상 고르거나 기타 글을 입력해야 합니다.");
        }

        var tagIdsByCategory = new LinkedHashMap<String, Long>();
        tags.forEach(tag -> tagIdsByCategory.put(tag.categoryCode(), tag.tagId()));
        var design = designs.save(DressDesign.builderInput(userId, usage, tagIdsByCategory, text));
        return new DesignResult(design.getId(), design.getKind(), design.getUsage(), tags, design.getFreeText());
    }

    private List<StyleTag> resolveTags(List<Long> tagIds) {
        var tags = new ArrayList<StyleTag>();
        var usedCategories = new HashSet<String>();
        for (var tagId : tagIds) {
            var tag = (tagId == null ? null : styleTags.findById(tagId).orElse(null));
            if (tag == null) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "DESIGN4001", "존재하지 않는 태그입니다.");
            }
            if (!usedCategories.add(tag.categoryCode())) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "DESIGN4002", "같은 분류에서는 하나만 고를 수 있습니다.");
            }
            tags.add(tag);
        }
        return tags;
    }
}
