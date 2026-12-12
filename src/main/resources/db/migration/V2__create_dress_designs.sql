-- owner_user_id와 (category_code, tag_id)는 users, style_tags 테이블이 추가된 뒤 외래 키를 건다.
CREATE TABLE dress_designs (
    id BIGINT NOT NULL AUTO_INCREMENT,
    owner_user_id BIGINT NULL,
    kind VARCHAR(20) NOT NULL,
    usage_type VARCHAR(20) NULL,
    parent_design_id BIGINT NULL,
    free_text VARCHAR(100) NULL,
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    KEY idx_dress_designs_owner (owner_user_id, kind, usage_type, created_at),
    CONSTRAINT fk_dress_designs_parent FOREIGN KEY (parent_design_id) REFERENCES dress_designs (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 분류마다 최대 하나만 고를 수 있어 (design_id, category_code)가 기본 키다.
CREATE TABLE design_tags (
    design_id BIGINT NOT NULL,
    category_code VARCHAR(30) NOT NULL,
    tag_id BIGINT NOT NULL,
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (design_id, category_code),
    CONSTRAINT fk_design_tags_design FOREIGN KEY (design_id) REFERENCES dress_designs (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
