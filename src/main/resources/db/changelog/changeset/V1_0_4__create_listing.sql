CREATE TABLE listing
(
    id                 UUID PRIMARY KEY,
    branch_id          UUID                   NOT NULL REFERENCES branch (id) ON DELETE CASCADE,
    title              VARCHAR(255)           NOT NULL,
    description        TEXT,
    original_price     NUMERIC(10, 2)         NOT NULL CHECK (original_price > 0),
    discounted_price   NUMERIC(10, 2)         NOT NULL CHECK (discounted_price > 0),
    initial_quantity   INT                    NOT NULL CHECK (initial_quantity > 0),
    available_quantity INT                    NOT NULL,
    expires_at         TIMESTAMPTZ            NOT NULL,
    status             VARCHAR(50)            NOT NULL,
    version            INT                    NOT NULL DEFAULT 0,
    created_at         TIMESTAMPTZ            NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at         TIMESTAMPTZ            NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CHECK (discounted_price < original_price)
);

CREATE INDEX idx_listing_branch_status ON listing (branch_id, status);
CREATE INDEX idx_listing_expires_at_active ON listing (expires_at) WHERE status = 'ACTIVE';
