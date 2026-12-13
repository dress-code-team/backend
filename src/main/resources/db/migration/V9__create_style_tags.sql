-- context 7f086e7의 domain/mvp-erd.md 기준. code는 API 응답에 필요해 추가했다. 병합 전에 마이그레이션 번호를 다시 확인한다.
-- 태그 목록이 확정되기 전이라 초기 데이터, 분류 코드 CHECK, design_tags·fitting_tags의 외래 키는 넣지 않는다.
CREATE TABLE style_tags (
    tag_id BIGINT NOT NULL AUTO_INCREMENT,
    category_code VARCHAR(30) NOT NULL,
    code VARCHAR(50) NOT NULL,
    label VARCHAR(50) NOT NULL,
    help VARCHAR(500) NULL,
    PRIMARY KEY (tag_id),
    UNIQUE KEY uk_style_tags_category_tag (category_code, tag_id),
    UNIQUE KEY uk_style_tags_category_label (category_code, label),
    UNIQUE KEY uk_style_tags_category_code (category_code, code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
