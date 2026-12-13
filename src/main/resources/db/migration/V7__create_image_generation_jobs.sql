-- 생성된 이미지 파일의 저장 위치. CURATED와 GENERATED에만 값이 있다.
ALTER TABLE dress_designs ADD COLUMN image_key VARCHAR(512) NULL;

-- 입력이나 결과 디자인이 지워지면 작업도 함께 지워 없는 디자인을 가리키지 않게 한다.
CREATE TABLE image_generation_jobs (
    job_id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    input_design_id BIGINT NOT NULL,
    result_design_id BIGINT NULL,
    request_key VARCHAR(100) NOT NULL,
    status VARCHAR(20) NOT NULL,
    error_code VARCHAR(50) NULL,
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    finished_at TIMESTAMP(6) NULL,
    PRIMARY KEY (job_id),
    UNIQUE KEY uk_image_generation_jobs_request (user_id, request_key),
    UNIQUE KEY uk_image_generation_jobs_result (result_design_id),
    KEY idx_image_generation_jobs_latest (user_id, status, finished_at),
    CONSTRAINT fk_image_generation_jobs_user FOREIGN KEY (user_id) REFERENCES users (user_id) ON DELETE CASCADE,
    CONSTRAINT fk_image_generation_jobs_input FOREIGN KEY (input_design_id)
        REFERENCES dress_designs (design_id) ON DELETE CASCADE,
    CONSTRAINT fk_image_generation_jobs_result FOREIGN KEY (result_design_id)
        REFERENCES dress_designs (design_id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 만드는 중인 작업을 대신 돌려받은 요청의 requestKey. 같은 키로 다시 보내면 새로 만들지 않고 그 작업을 돌려준다.
CREATE TABLE image_generation_job_request_keys (
    user_id BIGINT NOT NULL,
    request_key VARCHAR(100) NOT NULL,
    job_id BIGINT NOT NULL,
    PRIMARY KEY (user_id, request_key),
    CONSTRAINT fk_image_generation_job_request_keys_job FOREIGN KEY (job_id)
        REFERENCES image_generation_jobs (job_id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
