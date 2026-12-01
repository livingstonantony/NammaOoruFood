CREATE TABLE owner_push_tokens (
    token_hash CHAR(64) NOT NULL,
    owner_id BIGINT NOT NULL,
    token TEXT NOT NULL,
    created_at DATETIME NOT NULL,
    updated_at DATETIME NOT NULL,
    PRIMARY KEY (token_hash),
    INDEX idx_owner_push_tokens_owner (owner_id),
    CONSTRAINT fk_owner_push_tokens_owner
        FOREIGN KEY (owner_id) REFERENCES users(id) ON DELETE CASCADE
);
