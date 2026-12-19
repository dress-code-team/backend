-- 이전 그림을 바탕으로 고쳐 달라는 작업이 가리키는 그림. 새로 그리는 작업은 NULL이다.
-- 바탕 그림이 지워져도 작업 기록은 남기고, 그때는 새로 그린다.
ALTER TABLE image_generation_jobs
    ADD COLUMN base_design_id BIGINT NULL,
    ADD CONSTRAINT fk_image_generation_jobs_base FOREIGN KEY (base_design_id)
        REFERENCES dress_designs (design_id) ON DELETE SET NULL;
