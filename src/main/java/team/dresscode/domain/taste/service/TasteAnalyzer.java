package team.dresscode.domain.taste.service;

import java.util.List;
import java.util.stream.Stream;

import team.dresscode.domain.taste.repository.TasteReportRepository.Input;

public interface TasteAnalyzer {
    Result analyze(Input input);

    record Translation(String original, String term) {}

    record Result(List<String> likedTags, List<String> dislikedTags, List<Translation> translations,
            String requestSentence) {
        void validate(Input input) {
            if (requestSentence == null || requestSentence.isBlank()
                    || Stream.concat(likedTags.stream(), dislikedTags.stream()).anyMatch(String::isBlank)) {
                throw new IllegalArgumentException("리포트 내용이 비어 있습니다.");
            }
            for (var pair : translations) {
                if (pair.original().isBlank() || pair.term().isBlank()
                        || input.fittings().stream().flatMap(f -> Stream.of(f.likedText(), f.dislikedText()))
                                .noneMatch(text -> text != null && text.contains(pair.original()))) {
                    throw new IllegalArgumentException("평가 원문에서 확인할 수 없는 용어입니다.");
                }
            }
        }
    }
}
