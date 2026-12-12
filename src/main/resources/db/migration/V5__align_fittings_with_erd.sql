-- V3에서 로그인 연동 전에 쌓인 행은 실제 회원 ID와 매핑된 뒤에만 이관할 수 있다.
-- 누락된 소유자가 있으면 테이블이나 번호를 변경하기 전에 중단한다.
CREATE TEMPORARY TABLE fitting_owner_check (
    missing_users BIGINT NOT NULL,
    CONSTRAINT chk_fitting_owners_mapped CHECK (missing_users = 0)
);
INSERT INTO fitting_owner_check
SELECT COUNT(*) FROM (
    SELECT owner_user_id FROM fitting_sequences
    UNION SELECT owner_user_id FROM fitting_records
    UNION SELECT owner_user_id FROM fitting_photos
) owners LEFT JOIN users u ON u.user_id = owners.owner_user_id
WHERE u.user_id IS NULL;
DROP TEMPORARY TABLE fitting_owner_check;

ALTER TABLE users ADD COLUMN next_fitting_no BIGINT NOT NULL DEFAULT 1;
UPDATE users u JOIN fitting_sequences s ON s.owner_user_id = u.user_id
SET u.next_fitting_no = s.last_no + 1;

ALTER TABLE fitting_records
    RENAME COLUMN id TO fitting_id,
    RENAME COLUMN owner_user_id TO user_id,
    RENAME COLUMN sequence_no TO dress_no,
    RENAME COLUMN design_id TO reference_design_id;
ALTER TABLE fitting_records
    ADD CONSTRAINT fk_fitting_record_user FOREIGN KEY (user_id) REFERENCES users(user_id);

ALTER TABLE fitting_photos
    RENAME COLUMN id TO media_id,
    RENAME COLUMN owner_user_id TO user_id,
    RENAME COLUMN file_key TO storage_key,
    -- V3 사진에는 메타데이터가 없으므로 기존 파일에 임의 값을 넣지 않는다.
    ADD COLUMN mime_type VARCHAR(100),
    ADD COLUMN byte_size BIGINT UNSIGNED;
ALTER TABLE fitting_photos
    ADD CONSTRAINT fk_fitting_photo_user FOREIGN KEY (user_id) REFERENCES users(user_id);

DROP TABLE fitting_sequences;
