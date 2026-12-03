CREATE TABLE customer_push_tokens (
    token_hash CHAR(64) NOT NULL,
    customer_id BIGINT NOT NULL,
    token TEXT NOT NULL,
    created_at DATETIME NOT NULL,
    updated_at DATETIME NOT NULL,
    PRIMARY KEY (token_hash),
    INDEX idx_customer_push_tokens_customer (customer_id),
    CONSTRAINT fk_customer_push_tokens_customer
        FOREIGN KEY (customer_id) REFERENCES users(id) ON DELETE CASCADE
);
