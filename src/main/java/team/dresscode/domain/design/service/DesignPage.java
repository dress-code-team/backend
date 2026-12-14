package team.dresscode.domain.design.service;

import java.util.List;

public record DesignPage(List<DesignDetail> content, int page, int size, long totalElements, int totalPages) {
}
