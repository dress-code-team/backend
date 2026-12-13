-- context 7f086e7의 domain/mvp-erd.md 기준. 병합 전에 마이그레이션 번호를 다시 확인한다.
CREATE TABLE user_halls (
    user_id BIGINT NOT NULL,
    mood VARCHAR(20) NOT NULL,
    size VARCHAR(20) NOT NULL,
    name VARCHAR(100) NULL,
    PRIMARY KEY (user_id),
    CONSTRAINT fk_user_halls_user FOREIGN KEY (user_id) REFERENCES users (user_id) ON DELETE CASCADE,
    CONSTRAINT ck_user_halls_mood CHECK (mood IN ('BRIGHT', 'DARK', 'OUTDOOR')),
    CONSTRAINT ck_user_halls_size CHECK (size IN ('SMALL', 'MEDIUM', 'LARGE'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
