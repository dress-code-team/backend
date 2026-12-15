CREATE TABLE fitting_file_cleanup (
    cleanup_id BIGINT PRIMARY KEY AUTO_INCREMENT,
    storage_key VARCHAR(512) NOT NULL,
    retry_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    INDEX idx_cleanup_due (retry_at, cleanup_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
