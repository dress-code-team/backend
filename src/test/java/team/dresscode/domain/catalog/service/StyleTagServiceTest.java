package team.dresscode.domain.catalog.service;

import java.util.List;

import org.junit.jupiter.api.Test;

import team.dresscode.domain.catalog.repository.StyleTagRepository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class StyleTagServiceTest {
    private final StyleTagRepository repository = mock(StyleTagRepository.class);
    private final StyleTagService service = new StyleTagService(repository);

    @Test
    void keepsCategoriesWithoutTags() {
        when(repository.findAll()).thenReturn(List.of(
                new StyleTagRepository.Row(11, "SILHOUETTE", "A_LINE", "A라인", null)));

        assertThat(service.find("MATERIAL"))
                .containsExactly(new StyleTagService.Category(TagCategory.MATERIAL, List.of()));
        assertThat(service.find(null)).hasSize(TagCategory.values().length);
    }
}
