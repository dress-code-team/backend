package team.dresscode.domain.catalog.service;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;

import team.dresscode.common.response.ApiException;
import team.dresscode.common.response.ErrorCode;
import team.dresscode.domain.catalog.repository.StyleTagRepository;

@Service
public class StyleTagService {
    public record Category(TagCategory category, List<StyleTagRepository.Row> tags) {}

    private final StyleTagRepository styleTags;

    StyleTagService(StyleTagRepository styleTags) {
        this.styleTags = styleTags;
    }

    /** categoryCode가 비어 있으면 여섯 분류 전체를 돌려준다. */
    public List<Category> find(String categoryCode) {
        var categories = categories(categoryCode);
        var tags = styleTags.findAll().stream()
                .collect(Collectors.groupingBy(StyleTagRepository.Row::categoryCode));
        return categories.stream()
                .map(category -> new Category(category, tags.getOrDefault(category.name(), List.of())))
                .toList();
    }

    private static List<TagCategory> categories(String code) {
        if (code == null || code.isEmpty()) {
            return List.of(TagCategory.values());
        }
        return List.of(Arrays.stream(TagCategory.values())
                .filter(category -> category.name().equals(code))
                .findFirst()
                .orElseThrow(() -> new ApiException(ErrorCode.COMMON400)));
    }
}
