-- ============================================================
--  init-20-sys-tables.sql
--  Backend + client user system (11 sys_* tables)
--
--  Depends on: init-10-extensions.sql
--  Tables (11):
--    admin side (5): sys_admin_user / sys_admin_role / sys_admin_user_role
--                     / sys_admin_permission / sys_admin_role_permission
--    client side (5): sys_client_user / sys_client_role / sys_client_user_role
--                     / sys_client_permission / sys_client_role_permission
--    shared (1):      sys_refresh_token
--
--  Field naming deviation from spec resolved by P2 PR2 (sort → sort_order;
--  auth PK BIGSERIAL → BIGINT for 3 tables: admin_user / client_user / refresh_token)
--  remaining: password → password_hash (deferred to P2 PR1, DDL-1)
-- ============================================================

DO $$ BEGIN RAISE NOTICE 'init-20 sys_* 11 tables start'; END $$;

-- 1.1 admin user
CREATE TABLE IF NOT EXISTS sys_admin_user (
    id                BIGINT       PRIMARY KEY,
    username          VARCHAR(50)  NOT NULL,
    password_hash     VARCHAR(100) NOT NULL,
    nickname          VARCHAR(50),
    email             VARCHAR(100),
    phone             VARCHAR(20),
    avatar            VARCHAR(255),
    status            SMALLINT     NOT NULL DEFAULT 1,
    last_login_time   TIMESTAMPTZ,
    last_login_ip     VARCHAR(50),
    created_by        BIGINT,
    create_time       TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_by        BIGINT,
    update_time       TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    deleted           SMALLINT     NOT NULL DEFAULT 0
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_sys_admin_user_username_active
    ON sys_admin_user (username) WHERE deleted = 0;
COMMENT ON TABLE  sys_admin_user IS 'admin user table';
COMMENT ON COLUMN sys_admin_user.status IS '1=enabled 0=disabled';

-- 1.2 admin role
CREATE TABLE IF NOT EXISTS sys_admin_role (
    id           BIGINT PRIMARY KEY,
    code         VARCHAR(50)  NOT NULL,
    name         VARCHAR(50)  NOT NULL,
    description  VARCHAR(255),
    sort_order   INT          NOT NULL DEFAULT 0,
    status       SMALLINT     NOT NULL DEFAULT 1,
    created_by   BIGINT,
    create_time  TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_by   BIGINT,
    update_time  TIMESTAMPTZ,
    deleted      SMALLINT     NOT NULL DEFAULT 0
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_sys_admin_role_code_active
    ON sys_admin_role (code) WHERE deleted = 0;
COMMENT ON TABLE sys_admin_role IS 'admin role table';

-- 1.3 admin user-role (junction sec 3.5.9)
CREATE TABLE IF NOT EXISTS sys_admin_user_role (
    id           BIGINT PRIMARY KEY,
    user_id      BIGINT       NOT NULL,
    role_id      BIGINT       NOT NULL,
    status       SMALLINT     NOT NULL DEFAULT 1,
    created_by   BIGINT,
    create_time  TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_by   BIGINT,
    update_time  TIMESTAMPTZ,
    deleted      SMALLINT     NOT NULL DEFAULT 0
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_sys_admin_user_role_active
    ON sys_admin_user_role (user_id, role_id) WHERE deleted = 0;
CREATE INDEX IF NOT EXISTS idx_sys_admin_user_role_user ON sys_admin_user_role(user_id);
CREATE INDEX IF NOT EXISTS idx_sys_admin_user_role_role ON sys_admin_user_role(role_id);

-- 1.4 admin permission
CREATE TABLE IF NOT EXISTS sys_admin_permission (
    id           BIGINT PRIMARY KEY,
    code         VARCHAR(100) NOT NULL,
    name         VARCHAR(50)  NOT NULL,
    status       SMALLINT     NOT NULL DEFAULT 1,
    created_by   BIGINT,
    create_time  TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_by   BIGINT,
    update_time  TIMESTAMPTZ,
    deleted      SMALLINT     NOT NULL DEFAULT 0
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_sys_admin_permission_code_active
    ON sys_admin_permission (code) WHERE deleted = 0;

-- 1.5 admin role-permission (junction sec 3.5.9)
CREATE TABLE IF NOT EXISTS sys_admin_role_permission (
    id             BIGINT      PRIMARY KEY,
    role_id        BIGINT      NOT NULL,
    permission_id  BIGINT      NOT NULL,
    status         SMALLINT    NOT NULL DEFAULT 1,
    created_by     BIGINT,
    create_time    TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_by     BIGINT,
    update_time    TIMESTAMPTZ,
    deleted        SMALLINT    NOT NULL DEFAULT 0
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_sys_admin_role_permission_active
    ON sys_admin_role_permission (role_id, permission_id) WHERE deleted = 0;
CREATE INDEX IF NOT EXISTS idx_sys_admin_role_permission_role ON sys_admin_role_permission(role_id);

DO $$ BEGIN RAISE NOTICE 'init-20 admin (5 tables) OK'; END $$;
-- 2.1 client user
CREATE TABLE IF NOT EXISTS sys_client_user (
    id                BIGINT       PRIMARY KEY,
    username          VARCHAR(50)  NOT NULL,
    password_hash     VARCHAR(100) NOT NULL,
    nickname          VARCHAR(50),
    email             VARCHAR(100),
    phone             VARCHAR(20),
    avatar            VARCHAR(255),
    status            SMALLINT     NOT NULL DEFAULT 1,
    last_login_time   TIMESTAMPTZ,
    last_login_ip     VARCHAR(50),
    created_by        BIGINT,
    create_time       TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_by        BIGINT,
    update_time       TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    deleted           SMALLINT     NOT NULL DEFAULT 0
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_sys_client_user_username_active
    ON sys_client_user (username) WHERE deleted = 0;
COMMENT ON TABLE  sys_client_user IS 'client user table (normal user + VIP)';
COMMENT ON COLUMN sys_client_user.status IS '1=enabled 0=disabled';

-- 2.2 client role
CREATE TABLE IF NOT EXISTS sys_client_role (
    id           BIGINT PRIMARY KEY,
    code         VARCHAR(50)  NOT NULL,
    name         VARCHAR(50)  NOT NULL,
    description  VARCHAR(255),
    sort_order   INT          NOT NULL DEFAULT 0,
    status       SMALLINT     NOT NULL DEFAULT 1,
    created_by   BIGINT,
    create_time  TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_by   BIGINT,
    update_time  TIMESTAMPTZ,
    deleted      SMALLINT     NOT NULL DEFAULT 0
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_sys_client_role_code_active
    ON sys_client_role (code) WHERE deleted = 0;
COMMENT ON TABLE sys_client_role IS 'client role table';

-- 2.3 client user-role (junction sec 3.5.9)
CREATE TABLE IF NOT EXISTS sys_client_user_role (
    id           BIGINT PRIMARY KEY,
    user_id      BIGINT       NOT NULL,
    role_id      BIGINT       NOT NULL,
    status       SMALLINT     NOT NULL DEFAULT 1,
    created_by   BIGINT,
    create_time  TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_by   BIGINT,
    update_time  TIMESTAMPTZ,
    deleted      SMALLINT     NOT NULL DEFAULT 0
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_sys_client_user_role_active
    ON sys_client_user_role (user_id, role_id) WHERE deleted = 0;
CREATE INDEX IF NOT EXISTS idx_sys_client_user_role_user ON sys_client_user_role(user_id);
CREATE INDEX IF NOT EXISTS idx_sys_client_user_role_role ON sys_client_user_role(role_id);

-- 2.4 client permission
CREATE TABLE IF NOT EXISTS sys_client_permission (
    id           BIGINT PRIMARY KEY,
    code         VARCHAR(100) NOT NULL,
    name         VARCHAR(50)  NOT NULL,
    status       SMALLINT     NOT NULL DEFAULT 1,
    created_by   BIGINT,
    create_time  TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_by   BIGINT,
    update_time  TIMESTAMPTZ,
    deleted      SMALLINT     NOT NULL DEFAULT 0
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_sys_client_permission_code_active
    ON sys_client_permission (code) WHERE deleted = 0;

-- 2.5 client role-permission (junction sec 3.5.9)
CREATE TABLE IF NOT EXISTS sys_client_role_permission (
    id             BIGINT      PRIMARY KEY,
    role_id        BIGINT      NOT NULL,
    permission_id  BIGINT      NOT NULL,
    status         SMALLINT    NOT NULL DEFAULT 1,
    created_by     BIGINT,
    create_time    TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_by     BIGINT,
    update_time    TIMESTAMPTZ,
    deleted        SMALLINT    NOT NULL DEFAULT 0
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_sys_client_role_permission_active
    ON sys_client_role_permission (role_id, permission_id) WHERE deleted = 0;
CREATE INDEX IF NOT EXISTS idx_sys_client_role_permission_role ON sys_client_role_permission(role_id);

DO $$ BEGIN RAISE NOTICE 'init-20 client (5 tables) OK'; END $$;
-- 3 shared refresh token (admin + client share, user_type distinguishes)
CREATE TABLE IF NOT EXISTS sys_refresh_token (
    id          BIGINT       PRIMARY KEY,
    user_id     BIGINT       NOT NULL,
    user_type   VARCHAR(20)  NOT NULL,
    token       VARCHAR(100) NOT NULL,
    device      VARCHAR(100),
    ip          VARCHAR(50),
    expires_at  TIMESTAMPTZ  NOT NULL,
    revoked     SMALLINT     NOT NULL DEFAULT 0,
    status      SMALLINT     NOT NULL DEFAULT 1,
    created_by  BIGINT,
    create_time TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_by  BIGINT,
    update_time TIMESTAMPTZ,
    deleted     SMALLINT     NOT NULL DEFAULT 0
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_sys_refresh_token_active
    ON sys_refresh_token (token) WHERE deleted = 0;
CREATE INDEX IF NOT EXISTS idx_sys_refresh_user      ON sys_refresh_token(user_id);
CREATE INDEX IF NOT EXISTS idx_sys_refresh_user_type ON sys_refresh_token(user_type);
CREATE INDEX IF NOT EXISTS idx_sys_refresh_expires   ON sys_refresh_token(expires_at);

DO $$ BEGIN RAISE NOTICE 'init-20 sys_* 11 tables OK'; END $$;