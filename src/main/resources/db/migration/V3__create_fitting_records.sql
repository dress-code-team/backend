-- The account domain can attach owner FKs when the users table is available.
CREATE TABLE fitting_sequences (
    owner_user_id BIGINT PRIMARY KEY,
    last_no BIGINT NOT NULL
) ENGINE=InnoDB;

CREATE TABLE fitting_records (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    owner_user_id BIGINT NOT NULL,
    sequence_no BIGINT NOT NULL,
    shop_name TEXT NOT NULL,
    rating TINYINT NOT NULL CHECK (rating BETWEEN 1 AND 5),
    free_text VARCHAR(100),
    liked_text TEXT,
    disliked_text TEXT,
    design_id BIGINT UNIQUE,
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    UNIQUE (owner_user_id, sequence_no),
    UNIQUE (owner_user_id, id),
    FOREIGN KEY (design_id) REFERENCES dress_designs(design_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE fitting_tags (
    fitting_id BIGINT NOT NULL,
    category_code VARCHAR(30) NOT NULL,
    tag_id BIGINT NOT NULL,
    PRIMARY KEY (fitting_id, category_code),
    FOREIGN KEY (fitting_id) REFERENCES fitting_records(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- Photo upload creates an unbound row. A fitting can claim it only once.
CREATE TABLE fitting_photos (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    owner_user_id BIGINT NOT NULL,
    file_key VARCHAR(512) NOT NULL UNIQUE,
    fitting_id BIGINT,
    FOREIGN KEY (owner_user_id, fitting_id) REFERENCES fitting_records(owner_user_id, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
