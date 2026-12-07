-- All timestamps are stored in UTC. Money uses DECIMAL(10,2).

CREATE TABLE users (
    id            BIGINT AUTO_INCREMENT PRIMARY KEY,
    username      VARCHAR(50)  NULL,
    password_hash VARCHAR(255) NULL,
    role          ENUM('CUSTOMER', 'HOTEL_OWNER', 'ADMIN') NOT NULL,
    display_name  VARCHAR(100) NOT NULL,
    phone         VARCHAR(20)  NULL,
    active        BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at    DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at    DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    CONSTRAINT uq_users_username UNIQUE (username)
);

CREATE TABLE telegram_identities (
    telegram_user_id BIGINT NOT NULL PRIMARY KEY,
    user_id BIGINT NOT NULL,
    telegram_username VARCHAR(255) NULL,
    private_chat_id BIGINT NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    CONSTRAINT uq_telegram_user UNIQUE (user_id),
    CONSTRAINT fk_telegram_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
);

CREATE TABLE auth_sessions (
    id                 BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id            BIGINT      NOT NULL,
    refresh_token_hash CHAR(64)    NOT NULL,
    expires_at         DATETIME(3) NOT NULL,
    revoked_at         DATETIME(3) NULL,
    created_at         DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    CONSTRAINT uq_sessions_refresh_hash UNIQUE (refresh_token_hash),
    CONSTRAINT fk_sessions_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    INDEX idx_sessions_user (user_id)
);

CREATE TABLE hotels (
    id               BIGINT AUTO_INCREMENT PRIMARY KEY,
    owner_id         BIGINT       NOT NULL,
    name             VARCHAR(120) NOT NULL,
    description      VARCHAR(500) NULL,
    address          VARCHAR(255) NOT NULL,
    phone            VARCHAR(20)  NULL,
    image_url        VARCHAR(2048) NULL,
    approval_status  ENUM('PENDING', 'APPROVED', 'REJECTED', 'SUSPENDED') NOT NULL DEFAULT 'PENDING',
    accepting_orders BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at       DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at       DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    CONSTRAINT fk_hotels_owner FOREIGN KEY (owner_id) REFERENCES users (id),
    INDEX idx_hotels_owner (owner_id),
    INDEX idx_hotels_listing (approval_status, accepting_orders)
);

CREATE TABLE hotel_operating_hours (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    hotel_id    BIGINT   NOT NULL,
    day_of_week TINYINT  NOT NULL, -- 1 = Monday ... 7 = Sunday
    opens_at    TIME     NOT NULL,
    closes_at   TIME     NOT NULL, -- may be earlier than opens_at for overnight service
    CONSTRAINT fk_hours_hotel FOREIGN KEY (hotel_id) REFERENCES hotels (id) ON DELETE CASCADE,
    CONSTRAINT uq_hours_hotel_day UNIQUE (hotel_id, day_of_week),
    CONSTRAINT chk_hours_day CHECK (day_of_week BETWEEN 1 AND 7)
);

CREATE TABLE menu_categories (
    id         BIGINT AUTO_INCREMENT PRIMARY KEY,
    hotel_id   BIGINT       NOT NULL,
    name       VARCHAR(80)  NOT NULL,
    sort_order INT          NOT NULL DEFAULT 0,
    CONSTRAINT fk_categories_hotel FOREIGN KEY (hotel_id) REFERENCES hotels (id) ON DELETE CASCADE,
    CONSTRAINT uq_categories_hotel_name UNIQUE (hotel_id, name)
);

CREATE TABLE food_items (
    id                 BIGINT AUTO_INCREMENT PRIMARY KEY,
    hotel_id           BIGINT        NOT NULL,
    category_id        BIGINT        NULL,
    name               VARCHAR(120)  NOT NULL,
    description        VARCHAR(500)  NULL,
    price              DECIMAL(10,2) NOT NULL,
    available          BOOLEAN       NOT NULL DEFAULT TRUE,
    quantity_available INT           NULL,
    image_url          VARCHAR(2048) NULL,
    created_at         DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at         DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    CONSTRAINT fk_food_hotel FOREIGN KEY (hotel_id) REFERENCES hotels (id) ON DELETE CASCADE,
    CONSTRAINT fk_food_category FOREIGN KEY (category_id) REFERENCES menu_categories (id) ON DELETE SET NULL,
    CONSTRAINT chk_food_price CHECK (price >= 0),
    INDEX idx_food_hotel_available (hotel_id, available)
);

CREATE TABLE orders (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    customer_id BIGINT        NOT NULL,
    hotel_id    BIGINT        NOT NULL,
    status      ENUM('PLACED', 'ACCEPTED', 'PREPARING', 'READY_FOR_PICKUP', 'COMPLETED', 'REJECTED', 'CANCELLED') NOT NULL DEFAULT 'PLACED',
    total       DECIMAL(10,2) NOT NULL,
    note        VARCHAR(255)  NULL,
    idempotency_key VARCHAR(64) NULL,
    created_at  DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at  DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    CONSTRAINT fk_orders_customer FOREIGN KEY (customer_id) REFERENCES users (id),
    CONSTRAINT fk_orders_hotel FOREIGN KEY (hotel_id) REFERENCES hotels (id),
    CONSTRAINT uq_orders_idempotency UNIQUE (customer_id, idempotency_key),
    INDEX idx_orders_customer (customer_id, created_at),
    INDEX idx_orders_hotel_status (hotel_id, status, created_at)
);

-- Name and unit price are snapshots taken at order time.
CREATE TABLE order_items (
    id           BIGINT AUTO_INCREMENT PRIMARY KEY,
    order_id     BIGINT        NOT NULL,
    food_item_id BIGINT        NULL,
    item_name    VARCHAR(120)  NOT NULL,
    unit_price   DECIMAL(10,2) NOT NULL,
    quantity     INT           NOT NULL,
    line_total   DECIMAL(10,2) NOT NULL,
    CONSTRAINT fk_items_order FOREIGN KEY (order_id) REFERENCES orders (id) ON DELETE CASCADE,
    CONSTRAINT fk_items_food FOREIGN KEY (food_item_id) REFERENCES food_items (id) ON DELETE SET NULL,
    CONSTRAINT chk_items_qty CHECK (quantity > 0),
    INDEX idx_items_order (order_id)
);

CREATE TABLE notifications (
    id         BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id    BIGINT       NOT NULL,
    order_id   BIGINT       NOT NULL,
    type       ENUM('ORDER_ACCEPTED', 'ORDER_REJECTED', 'ORDER_PREPARING', 'ORDER_READY', 'ORDER_COMPLETED') NOT NULL,
    title      VARCHAR(120) NOT NULL,
    message    VARCHAR(255) NOT NULL,
    read_at    DATETIME(3)  NULL,
    created_at DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    CONSTRAINT fk_notif_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT fk_notif_order FOREIGN KEY (order_id) REFERENCES orders (id) ON DELETE CASCADE,
    CONSTRAINT uq_notif_order_type UNIQUE (order_id, type),
    INDEX idx_notif_user (user_id, read_at, created_at)
);

CREATE TABLE telegram_bot_state (
    id TINYINT PRIMARY KEY,
    next_offset BIGINT NULL,
    last_update_at DATETIME(3) NULL
);
INSERT INTO telegram_bot_state (id) VALUES (1);

CREATE TABLE telegram_outbox (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    order_id BIGINT NULL,
    order_status VARCHAR(32) NULL,
    update_id BIGINT NULL,
    message TEXT NOT NULL,
    attempts INT NOT NULL DEFAULT 0,
    next_attempt_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    lease_until DATETIME(3) NULL,
    lease_token VARCHAR(36) NULL,
    sent_at DATETIME(3) NULL,
    failed_at DATETIME(3) NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    open_mini_app BOOLEAN NOT NULL DEFAULT FALSE,
    CONSTRAINT fk_telegram_outbox_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT fk_telegram_outbox_order FOREIGN KEY (order_id) REFERENCES orders (id) ON DELETE CASCADE,
    CONSTRAINT uq_telegram_outbox_order_status UNIQUE (order_id, order_status),
    CONSTRAINT uq_telegram_outbox_update UNIQUE (update_id),
    INDEX idx_telegram_outbox_pending (sent_at, failed_at, next_attempt_at, lease_until)
);

CREATE TABLE owner_push_tokens (
    token_hash CHAR(64) NOT NULL,
    owner_id BIGINT NOT NULL,
    token TEXT NOT NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (token_hash),
    INDEX idx_owner_push_tokens_owner (owner_id),
    CONSTRAINT fk_owner_push_tokens_owner
        FOREIGN KEY (owner_id) REFERENCES users(id) ON DELETE CASCADE
);

CREATE TABLE customer_push_tokens (
    token_hash CHAR(64) NOT NULL,
    customer_id BIGINT NOT NULL,
    token TEXT NOT NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (token_hash),
    INDEX idx_customer_push_tokens_customer (customer_id),
    CONSTRAINT fk_customer_push_tokens_customer
        FOREIGN KEY (customer_id) REFERENCES users(id) ON DELETE CASCADE
);
