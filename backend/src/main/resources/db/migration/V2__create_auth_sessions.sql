-- One row per issued token (specs/001-user-authentication/data-model.md §2; ADR-002).
-- Only the SHA-256 hash of the token is stored, never the raw token.

CREATE TABLE auth_sessions (
    id         UUID        NOT NULL,
    user_id    BIGINT      NOT NULL,
    token_hash CHAR(64)    NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    expires_at TIMESTAMPTZ NOT NULL,
    revoked_at TIMESTAMPTZ,

    CONSTRAINT pk_auth_sessions PRIMARY KEY (id),
    CONSTRAINT fk_auth_sessions_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    -- Used for the lookup on every authenticated request.
    CONSTRAINT uq_auth_sessions_token_hash UNIQUE (token_hash),
    CONSTRAINT ck_auth_sessions_expiry CHECK (expires_at > created_at)
);

CREATE INDEX ix_auth_sessions_user_id ON auth_sessions (user_id);

COMMENT ON COLUMN auth_sessions.token_hash IS 'Lowercase hex SHA-256 of the raw token.';
COMMENT ON COLUMN auth_sessions.revoked_at IS 'Set at logout. Non-null means revoked.';
