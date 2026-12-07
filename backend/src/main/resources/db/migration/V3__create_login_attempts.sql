-- Failed login attempts for the two sliding-window rate limits of FR-006
-- (specs/001-user-authentication/data-model.md §3; research.md R7).
-- Personal data (email, IP): rows are deleted 24 hours after the attempt (NFR-003).

CREATE TABLE login_attempts (
    id            BIGINT       GENERATED ALWAYS AS IDENTITY,
    -- Normalized email as supplied. No foreign key: unregistered emails are recorded and
    -- limited exactly like registered ones (FR-006, NFR-003).
    email         VARCHAR(254) NOT NULL,
    ip_address    INET         NOT NULL,
    attempted_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    pair_reset_at TIMESTAMPTZ,

    CONSTRAINT pk_login_attempts PRIMARY KEY (id),
    CONSTRAINT ck_login_attempts_pair_reset CHECK (pair_reset_at IS NULL OR pair_reset_at >= attempted_at)
);

-- Email + IP count and the success reset.
CREATE INDEX ix_login_attempts_email_ip_attempted ON login_attempts (email, ip_address, attempted_at);
-- Per-IP count.
CREATE INDEX ix_login_attempts_ip_attempted ON login_attempts (ip_address, attempted_at);
-- 24-hour retention delete.
CREATE INDEX ix_login_attempts_attempted ON login_attempts (attempted_at);

COMMENT ON COLUMN login_attempts.pair_reset_at IS
    'Set when a successful login from the same email + IP resets that pair''s count. The per-IP count ignores it.';
