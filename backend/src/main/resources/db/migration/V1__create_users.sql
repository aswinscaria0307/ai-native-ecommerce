-- Accounts (specs/001-user-authentication/data-model.md §1).
-- No seed rows: until registration exists, accounts are created only by test fixtures
-- (data-model.md -> Creating accounts; constitution §VII).

CREATE TABLE users (
    id            BIGINT       GENERATED ALWAYS AS IDENTITY,
    email         VARCHAR(254) NOT NULL,
    password_hash VARCHAR(100) NOT NULL,
    role          VARCHAR(20)  NOT NULL,
    status        VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE',
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),

    CONSTRAINT pk_users PRIMARY KEY (id),
    -- Also the lookup index for login.
    CONSTRAINT uq_users_email UNIQUE (email),
    -- Only the normalized form is stored (research.md R5).
    CONSTRAINT ck_users_email_normalized CHECK (email = lower(btrim(email))),
    CONSTRAINT ck_users_role CHECK (role IN ('CUSTOMER', 'ADMIN')),
    CONSTRAINT ck_users_status CHECK (status IN ('ACTIVE', 'DISABLED'))
);

COMMENT ON COLUMN users.password_hash IS 'BCrypt hash (cost 12). Never plaintext.';
COMMENT ON COLUMN users.updated_at IS 'Set by the application whenever the row changes.';
