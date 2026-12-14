-- 취향 탐색에서 기본 이미지에 누른 좋아요, 싫어요. 한 사람이 한 이미지에 하나만 남기고, 다시 누르면 덮어쓴다.
-- API가 feedbackId를 돌려줘서 feedback_id를 따로 두고, (user_id, design_id)는 유일 제약으로 지킨다.
-- 회원이나 이미지가 지워지면 평가도 함께 지운다.
CREATE TABLE taste_feedback (
    feedback_id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    design_id BIGINT NOT NULL,
    preference VARCHAR(10) NOT NULL,
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (feedback_id),
    UNIQUE KEY uk_taste_feedback_user_design (user_id, design_id),
    KEY idx_taste_feedback_recent (user_id, updated_at),
    CONSTRAINT fk_taste_feedback_user FOREIGN KEY (user_id) REFERENCES users (user_id) ON DELETE CASCADE,
    CONSTRAINT fk_taste_feedback_design FOREIGN KEY (design_id) REFERENCES dress_designs (design_id) ON DELETE CASCADE,
    CONSTRAINT ck_taste_feedback_preference CHECK (preference IN ('LIKE', 'DISLIKE'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
