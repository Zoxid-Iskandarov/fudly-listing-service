CREATE TABLE branch
(
    id            UUID PRIMARY KEY,
    merchant_id   UUID                   NOT NULL REFERENCES merchant (id) ON DELETE CASCADE,
    address       VARCHAR(255)           NOT NULL,
    location      GEOGRAPHY(POINT, 4326) NOT NULL,
    timezone      VARCHAR(50)            NOT NULL,
    open24x7      BOOLEAN                NOT NULL DEFAULT FALSE,
    opening_hours JSONB,
    status        VARCHAR(50)            NOT NULL,
    created_at    TIMESTAMPTZ            NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at    TIMESTAMPTZ            NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_branch_merchant_id ON branch (merchant_id);
CREATE INDEX idx_branch_location ON branch USING GIST (location);
