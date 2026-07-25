-- ============================================================
--  init-70-ai-config-tables.sql
--  AI config tables (3 P2 ai_* tables: Provider / Model / Config Audit)
--
--  Depends on: init-20-sys-tables.sql (no sys_* dep actually)
--  Tables:
--    ai_provider_config       AI Provider config (base_url + api_key + default_model)
--    ai_model_config          AI Model config (FK references provider_code)
--    ai_config_audit_log      AI config change audit (separated from P1 ai_audit_log)
--
--  api_key currently plaintext, P2.5 changes to BYTEA + pgcrypto (defer P3-B)
-- ============================================================

DO $$ BEGIN RAISE NOTICE 'init-70 AI config tables start'; END $$;

-- sec P2-3, AI Provider config table
CREATE TABLE IF NOT EXISTS ai_provider_config (
    id             BIGSERIAL    PRIMARY KEY,
    provider_code  VARCHAR(64)  NOT NULL,
    base_url       VARCHAR(512) NOT NULL,
    api_key        VARCHAR(512) NOT NULL,
    default_model  VARCHAR(64),
    timeout_millis INT          NOT NULL DEFAULT 60000,
    status         SMALLINT     NOT NULL DEFAULT 1 CHECK (status IN (0, 1)),
    remark         VARCHAR(256),
    create_time    TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    update_time    TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    created_by     BIGINT,
    updated_by     BIGINT,
    deleted        SMALLINT     NOT NULL DEFAULT 0 CHECK (deleted IN (0, 1))
);
-- Full-table UNIQUE (required for FK reference on provider_code)
ALTER TABLE ai_provider_config ADD CONSTRAINT uk_ai_provider_code UNIQUE (provider_code);
CREATE INDEX IF NOT EXISTS idx_ai_provider_status ON ai_provider_config (status, deleted);

COMMENT ON TABLE  ai_provider_config IS 'AI Provider config (api_key plaintext, P2.5 encrypts)';
COMMENT ON COLUMN ai_provider_config.provider_code IS 'Provider code (UK, soft-deleted same-name rebuild needs _archived_yyyymmdd suffix)';
COMMENT ON COLUMN ai_provider_config.api_key IS 'API-key plaintext; P2.5 changes to BYTEA + pgcrypto';

-- sec P2-4, AI Model config table (FK references ai_provider_config)
CREATE TABLE IF NOT EXISTS ai_model_config (
    id             BIGSERIAL    PRIMARY KEY,
    provider_code  VARCHAR(64)  NOT NULL,
    model_code     VARCHAR(128) NOT NULL,
    model_name     VARCHAR(128) NOT NULL,
    model_type     VARCHAR(16)  NOT NULL,
    extra_params   JSONB,
    remark         VARCHAR(256),
    is_default     SMALLINT     NOT NULL DEFAULT 0 CHECK (is_default IN (0, 1)),
    priority       INT          NOT NULL DEFAULT 0,
    max_tokens     INT          NOT NULL DEFAULT 4096 CHECK (max_tokens > 0),
    status         SMALLINT     NOT NULL DEFAULT 1 CHECK (status IN (0, 1)),
    create_time    TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    update_time    TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    created_by     BIGINT,
    updated_by     BIGINT,
    deleted        SMALLINT     NOT NULL DEFAULT 0 CHECK (deleted IN (0, 1))
);
-- Full-table UNIQUE (for seed-1 ON CONFLICT (model_code) inference)
ALTER TABLE ai_model_config ADD CONSTRAINT uk_ai_model_code UNIQUE (model_code);

CREATE INDEX IF NOT EXISTS idx_ai_model_provider
    ON ai_model_config (provider_code, status, deleted);
CREATE INDEX IF NOT EXISTS idx_ai_model_type_status
    ON ai_model_config (model_type, status, priority DESC);
-- at most 1 default per model_type (partial unique)
CREATE UNIQUE INDEX IF NOT EXISTS uk_ai_model_default_per_type
    ON ai_model_config (model_type) WHERE is_default = 1 AND deleted = 0;

COMMENT ON TABLE  ai_model_config     IS 'AI Model config (FK references Provider, soft-ref: Provider delete not cascade)';
COMMENT ON COLUMN ai_model_config.extra_params IS 'extra params JSON (model-specific config, e.g. temperature / top_p override)';
COMMENT ON COLUMN ai_model_config.is_default   IS 'at most 1 row per model_type = 1 (global default, partial unique uk_ai_model_default_per_type enforced)';

-- sec P2-5, AI config change audit (separated from P1 ai_audit_log which is skill exec audit)
DO $$ BEGIN RAISE NOTICE 'init-70 sec P2-5 ai_config_audit_log start'; END $$;

CREATE TABLE IF NOT EXISTS ai_config_audit_log (
    id           BIGSERIAL    PRIMARY KEY,
    config_type  VARCHAR(32)  NOT NULL,
    target_code  VARCHAR(128) NOT NULL,
    action       VARCHAR(16)  NOT NULL,
    actor_id     BIGINT       NOT NULL,
    actor_name   VARCHAR(64),
    diff         JSONB,
    trace_id     VARCHAR(64),
    invoked_at   TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    success      SMALLINT     NOT NULL DEFAULT 1 CHECK (success IN (0, 1)),
    create_time  TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    update_time  TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    created_by   BIGINT,
    updated_by   BIGINT,
    deleted      SMALLINT     NOT NULL DEFAULT 0 CHECK (deleted IN (0, 1))
);

CREATE INDEX IF NOT EXISTS idx_ai_config_audit_trace
    ON ai_config_audit_log (trace_id);
CREATE INDEX IF NOT EXISTS idx_ai_config_audit_target
    ON ai_config_audit_log (config_type, target_code);
CREATE INDEX IF NOT EXISTS idx_ai_config_audit_time
    ON ai_config_audit_log (invoked_at DESC);
CREATE INDEX IF NOT EXISTS idx_ai_config_audit_success
    ON ai_config_audit_log (success);

DO $$ BEGIN RAISE NOTICE 'init-70 AI config tables OK (3 tables)'; END $$;