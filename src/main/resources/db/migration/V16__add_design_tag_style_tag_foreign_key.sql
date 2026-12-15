-- V2에서 미뤄 둔 태그 사전 외래 키. 분류와 태그를 함께 묶어, 사전에 없는 태그와 분류가 맞지 않는 태그를 막는다.
-- 사용 중인 태그는 사전에서 지울 수 없다. 사전에 없는 태그가 남아 있으면 여기서 중단된다.
ALTER TABLE design_tags
    ADD CONSTRAINT fk_design_tags_style_tag FOREIGN KEY (category_code, tag_id)
        REFERENCES style_tags (category_code, tag_id);
