-- V2에서 미뤄 둔 소유자 외래 키. 회원이 지워지면 그 회원의 디자인(태그, 생성 작업 포함)도 함께 지운다.
-- CURATED 디자인은 소유자가 없어 user_id가 NULL이다.
-- 로그인 연동 전에 임시 사용자 ID로 쌓인 행이 남아 있으면 여기서 중단된다. 로컬 DB는 다시 만들어야 한다.
ALTER TABLE dress_designs
    ADD CONSTRAINT fk_dress_designs_user FOREIGN KEY (user_id) REFERENCES users (user_id) ON DELETE CASCADE;
