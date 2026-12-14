-- context 8def070의 domain/mvp-erd.md(users의 닉네임·용어 설정). 기본값은 명세에 없어 켠 상태로 정했다.
ALTER TABLE users ADD COLUMN terminology_enabled BOOLEAN NOT NULL DEFAULT TRUE;
