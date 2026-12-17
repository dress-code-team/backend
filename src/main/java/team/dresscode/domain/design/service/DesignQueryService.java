package team.dresscode.domain.design.service;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import team.dresscode.common.response.ApiException;
import team.dresscode.common.storage.ImageStorage;
import team.dresscode.domain.design.repository.DesignKind;
import team.dresscode.domain.design.repository.DesignUsage;
import team.dresscode.domain.design.repository.DressDesign;
import team.dresscode.domain.design.repository.DressDesignRepository;
import team.dresscode.domain.design.repository.ImageGenerationJob;
import team.dresscode.domain.design.repository.ImageGenerationJobRepository;

/** 저장된 디자인을 읽는다. */
@Service
public class DesignQueryService {
    public static final int MAX_PAGE_SIZE = 50;

    private final DressDesignRepository designs;
    private final ImageGenerationJobRepository jobs;
    private final StyleTagReader styleTags;
    private final ImageStorage storage;
    private final BaseGenerationLimit baseLimit;

    DesignQueryService(DressDesignRepository designs, ImageGenerationJobRepository jobs,
            StyleTagReader styleTags, ImageStorage storage, BaseGenerationLimit baseLimit) {
        this.designs = designs;
        this.jobs = jobs;
        this.styleTags = styleTags;
        this.storage = storage;
        this.baseLimit = baseLimit;
    }

    /** 기본 이미지(CURATED)는 누구나, 빌더 입력과 생성된 이미지는 만든 사람만 본다. */
    @Transactional(readOnly = true)
    public DesignDetail find(Long userId, Long designId) {
        var design = designs.findById(designId)
                .filter(found -> found.getKind() == DesignKind.CURATED || userId.equals(found.getOwnerUserId()))
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "DESIGN404", "디자인을 찾을 수 없습니다."));
        if (design.getKind() != DesignKind.GENERATED) {
            return detail(design, null);
        }
        var input = jobs.findByResultDesignIdIn(List.of(design.getId())).stream().findFirst()
                .flatMap(job -> designs.findById(job.getInputDesignId()));
        return detail(design, input.orElse(null));
    }

    /** 내 기본 시안을 앞으로 더 만들 수 있는 횟수. 만들어진 기본 시안이 아니면 null이다. */
    @Transactional(readOnly = true)
    public Integer remainingGenerations(Long userId, DesignDetail design) {
        return design.kind() == DesignKind.GENERATED && design.usage() == DesignUsage.BASE
                ? baseLimit.remaining(userId) : null;
    }

    /** 성공한 작업으로 만든 내 이미지를 최근에 끝난 작업부터. usage가 null이면 전체다. */
    @Transactional(readOnly = true)
    public DesignPage findGenerated(Long userId, DesignUsage usage, int page, int size) {
        if (page < 0) {
            throw ApiException.badRequest("page는 0 이상이어야 합니다.");
        }
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw ApiException.badRequest("size는 1 이상 " + MAX_PAGE_SIZE + " 이하여야 합니다.");
        }
        // 건너뛸 개수가 int 범위를 넘으면 조회 자체가 실패한다.
        if ((long) page * size > Integer.MAX_VALUE) {
            throw ApiException.badRequest("page가 너무 큽니다.");
        }
        var found = designs.findGenerated(userId, usage, PageRequest.of(page, size));
        var generatedIds = found.getContent().stream().map(DressDesign::getId).toList();
        // 이미지마다 따로 읽지 않도록 작업과 빌더 입력을 한 번씩만 조회한다.
        Map<Long, Long> inputIdByGeneratedId = generatedIds.isEmpty() ? Map.of()
                : jobs.findByResultDesignIdIn(generatedIds).stream()
                        .collect(Collectors.toMap(ImageGenerationJob::getResultDesignId,
                                ImageGenerationJob::getInputDesignId));
        Map<Long, DressDesign> inputs = inputIdByGeneratedId.isEmpty() ? Map.of()
                : designs.findAllWithTags(inputIdByGeneratedId.values()).stream()
                        .collect(Collectors.toMap(DressDesign::getId, Function.identity()));
        var content = found.getContent().stream()
                .map(design -> {
                    var inputId = inputIdByGeneratedId.get(design.getId());
                    return detail(design, inputId == null ? null : inputs.get(inputId));
                })
                .toList();
        return new DesignPage(content, page, size, found.getTotalElements(), found.getTotalPages());
    }

    /** 취향 탐색에 보여 줄 기본 이미지를 선택지가 다양하게 섞이도록 고른다. 준비된 이미지가 limit보다 적으면 있는 만큼이다. */
    @Transactional(readOnly = true)
    public List<DesignDetail> pickCurated(int limit) {
        if (limit < 1) {
            throw ApiException.badRequest("limit은 1 이상이어야 합니다.");
        }
        // 운영은 JRE라 RandomGenerator.getDefault()가 쓰는 jdk.random 모듈이 없다.
        return CuratedDesignSelector.select(designs.findCuratedWithTags(), limit, ThreadLocalRandom.current()).stream()
                .map(design -> detail(design, null))
                .toList();
    }

    /** input은 생성된 이미지를 만든 빌더 입력이다. 생성된 이미지가 아니면 null이고 디자인 자신의 태그를 쓴다. */
    private DesignDetail detail(DressDesign design, DressDesign input) {
        var source = input == null ? design : input;
        var tags = source.getTagIdsByCategory().values().stream()
                .map(styleTags::findById)
                .flatMap(Optional::stream)
                .sorted(Comparator.comparing(StyleTag::tagId))
                .toList();
        return new DesignDetail(design.getId(), design.getKind(), design.getUsage(),
                storage.urlOf(design.getImageKey()), input == null ? null : input.getId(),
                tags, source.getFreeText(), design.getCreatedAt());
    }
}
