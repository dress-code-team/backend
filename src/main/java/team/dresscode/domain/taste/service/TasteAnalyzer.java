package team.dresscode.domain.taste.service;

import java.util.List;
import java.util.stream.Stream;

import team.dresscode.domain.taste.repository.TasteReportRepository.Input;

public interface TasteAnalyzer {
    Result analyze(Input input);

    record Translation(String original, String term) {}

    record Result(List<String> likedTags, List<String> dislikedTags, List<Translation> translations,
            String requestSentence) {
        /** 평가 글에 없는 표현은 내가 쓴 말로 보여 줄 수 없으므로 그 항목만 빼고 나머지 리포트는 살린다. */
        Result verified(Input input) {
            if (requestSentence == null || requestSentence.isBlank()
                    || Stream.concat(likedTags.stream(), dislikedTags.stream()).anyMatch(String::isBlank)) {
                throw new IllegalArgumentException("리포트 내용이 비어 있습니다.");
            }
            var quoted = translations.stream()
                    .filter(pair -> !pair.original().isBlank() && !pair.term().isBlank())
                    .filter(pair -> input.fittings().stream()
                            .flatMap(f -> Stream.of(f.likedText(), f.dislikedText()))
                            .anyMatch(text -> text != null && text.contains(pair.original())))
                    .toList();
            return new Result(likedTags, dislikedTags, quoted, requestSentence);
        }
    }
}
