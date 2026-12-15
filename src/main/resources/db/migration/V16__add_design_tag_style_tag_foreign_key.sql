-- V2에서 미뤄 둔 태그 사전 외래 키. 분류와 태그를 함께 묶어, 사전에 없는 태그와 분류가 맞지 않는 태그를 막는다.
-- 사용 중인 태그는 사전에서 지울 수 없다.
-- 태그 사전이 생기기 전에 임시 태그로 저장한 연결이 남아 있으면 외래 키를 걸 수 없어 먼저 지운다.
-- 운영 DB에는 그런 행이 없는 것을 확인했다(2026-12-15).
DELETE design_tag FROM design_tags design_tag
LEFT JOIN style_tags style_tag
    ON style_tag.category_code = design_tag.category_code AND style_tag.tag_id = design_tag.tag_id
WHERE style_tag.tag_id IS NULL;

ALTER TABLE design_tags
    ADD CONSTRAINT fk_design_tags_style_tag FOREIGN KEY (category_code, tag_id)
        REFERENCES style_tags (category_code, tag_id);
