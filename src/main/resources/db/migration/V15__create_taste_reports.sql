-- V14는 피팅 첨부 정리(#52)에서 사용한다.
CREATE TABLE taste_reports (
    report_id BIGINT PRIMARY KEY AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    status VARCHAR(16) NOT NULL,
    record_count INT NOT NULL CHECK (record_count > 0),
    result_json JSON,
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    finished_at TIMESTAMP(6),
    CONSTRAINT fk_report_user FOREIGN KEY (user_id) REFERENCES users(user_id) ON DELETE CASCADE,
    INDEX idx_report_owner_status (user_id, status, report_id),
    CONSTRAINT ck_report_state CHECK (
        (status IN ('PENDING', 'RUNNING') AND finished_at IS NULL AND result_json IS NULL)
        OR (status = 'SUCCEEDED' AND finished_at IS NOT NULL AND result_json IS NOT NULL)
        OR (status = 'FAILED' AND finished_at IS NOT NULL AND result_json IS NULL)
    )
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
