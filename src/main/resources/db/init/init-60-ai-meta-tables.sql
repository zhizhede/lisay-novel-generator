-- ============================================================
--  init-60-ai-meta-tables.sql
--  AI framework metadata tables (4 P1 ai_* tables + health view)
--
--  Depends on: init-10-extensions.sql (pgvector + pg_trgm)
--  Tables:
--    ai_skill_definition     AI Skill JSONB-driven definition
--    ai_tool_definition      AI Tool metadata (startup reflection sync)
--    ai_knowledge_chunk      AI knowledge base vector (pgvector + HNSW)
--    ai_audit_log            AI audit log + Token usage
--    v_ai_health             Startup health check view
--
--  Design: docs/plans/2026-07-22-ai-framework-design.md
-- ============================================================

DO $$ BEGIN RAISE NOTICE 'init-60 AI meta tables start (requires pgvector)'; END $$;

-- 3) AI Skill definition table (JSONB-driven)
CREATE TABLE IF NOT EXISTS ai_skill_definition (
    id                BIGSERIAL    PRIMARY KEY,
    code              VARCHAR(64)  NOT NULL,
    name              VARCHAR(128) NOT NULL,
    description       TEXT         NOT NULL,
    system_prompt     TEXT         NOT NULL,
    enable_rag        BOOLEAN      NOT NULL DEFAULT FALSE,
    rag_config        JSONB        NULL,
    allow_tool_codes  JSONB        NOT NULL DEFAULT '[]'::jsonb,
    max_tool_loop     INT          NOT NULL DEFAULT 3,
    model_constraint  JSONB        NULL,
    llm_params        JSONB        NULL,
    status            SMALLINT     NOT NULL DEFAULT 1
                      CHECK (status IN (0, 1)),
    version           INT          NOT NULL DEFAULT 1,
    deleted           SMALLINT     NOT NULL DEFAULT 0
                      CHECK (deleted IN (0, 1)),
    create_time       TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    update_time       TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    created_by        BIGINT       NULL,
    updated_by        BIGINT       NULL,
    CONSTRAINT ai_skill_loop_chk   CHECK (max_tool_loop BETWEEN 1 AND 20)
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_ai_skill_definition_code_active
    ON ai_skill_definition (code) WHERE deleted = 0;
CREATE INDEX IF NOT EXISTS idx_ai_skill_status_code ON ai_skill_definition(status, code);

COMMENT ON TABLE  ai_skill_definition IS 'AI Skill JSONB-driven definition';
COMMENT ON COLUMN ai_skill_definition.rag_config       IS 'embed structure: collection / topK / threshold / filter / auto_format_chunk / max_chunk_chars';
COMMENT ON COLUMN ai_skill_definition.allow_tool_codes IS 'varchar[] form, e.g. ["novel.outline.write","knowledge.retrieve"]';
-- 4) AI Tool metadata (startup reflection sync, DB is mirror)
CREATE TABLE IF NOT EXISTS ai_tool_definition (
    id                BIGSERIAL    PRIMARY KEY,
    code              VARCHAR(128) NOT NULL,
    name              VARCHAR(128) NOT NULL,
    description       TEXT         NOT NULL,
    parameters_schema JSONB        NOT NULL,
    scopes            JSONB        NOT NULL DEFAULT '[]'::jsonb,
    timeout_seconds   INT          NOT NULL DEFAULT 15,
    version           INT          NOT NULL DEFAULT 1,
    status            SMALLINT     NOT NULL DEFAULT 1
                      CHECK (status IN (0, 1)),
    deleted           SMALLINT     NOT NULL DEFAULT 0
                      CHECK (deleted IN (0, 1)),
    create_time       TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    update_time       TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    created_by        BIGINT       NULL,
    updated_by        BIGINT       NULL,
    CONSTRAINT ai_tool_timeout_chk CHECK (timeout_seconds BETWEEN 1 AND 120)
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_ai_tool_definition_code_active
    ON ai_tool_definition (code) WHERE deleted = 0;
CREATE INDEX IF NOT EXISTS idx_ai_tool_status_code ON ai_tool_definition(status, code);

COMMENT ON TABLE  ai_tool_definition IS 'AI Tool metadata - design doc Part 3';
COMMENT ON COLUMN ai_tool_definition.parameters_schema IS 'Java reflection is source of truth (sync at startup), DB is mirror';
COMMENT ON COLUMN ai_tool_definition.version IS 'interface signature hash truncated, advances on reflection signature change';

-- 5) AI knowledge vector table (pgvector + HNSW)
--    dim N determined by EmbeddingClient.getDimension() (v1 default 1536)
--    when model changes dimension, need ALTER TABLE + DROP/CREATE INDEX
CREATE TABLE IF NOT EXISTS ai_knowledge_chunk (
    id           BIGSERIAL    PRIMARY KEY,
    collection   VARCHAR(64)  NOT NULL,
    doc_id       VARCHAR(64)  NOT NULL,
    chunk_index  INT          NOT NULL,
    content      TEXT         NOT NULL,
    embedding    vector(1536) NOT NULL,
    metadata     JSONB        NOT NULL DEFAULT '{}'::jsonb,
    status       SMALLINT     NOT NULL DEFAULT 1
                 CHECK (status IN (0, 1)),
    create_time  TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    update_time  TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    created_by   BIGINT       NULL,
    updated_by   BIGINT       NULL,
    deleted      SMALLINT     NOT NULL DEFAULT 0
                 CHECK (deleted IN (0, 1))
);
CREATE UNIQUE INDEX IF NOT EXISTS ai_kc_unique_active
    ON ai_knowledge_chunk (collection, doc_id, chunk_index) WHERE deleted = 0;
CREATE INDEX IF NOT EXISTS idx_ai_kc_embedding_hnsw
    ON ai_knowledge_chunk
    USING hnsw (embedding vector_cosine_ops)
    WITH (m = 16, ef_construction = 64);
CREATE INDEX IF NOT EXISTS idx_ai_kc_collection_deleted ON ai_knowledge_chunk(collection, deleted);

COMMENT ON TABLE  ai_knowledge_chunk IS 'AI knowledge vector table - design doc Part 6';
COMMENT ON COLUMN ai_knowledge_chunk.embedding IS 'dim N from EmbeddingClient.getDimension(), changing requires sync HNSW index';

-- 6) AI startup health check view (Actuator reference)
CREATE OR REPLACE VIEW v_ai_health AS
SELECT
    (SELECT COUNT(*) FROM pg_indexes
     WHERE indexname = 'idx_ai_kc_embedding_hnsw') AS hnsw_index_count,
    (SELECT COUNT(*) FROM pg_extension WHERE extname = 'vector')        AS pgvector_count;
COMMENT ON VIEW v_ai_health IS 'AI startup health check - design doc Part 6.7';
-- 7) AI audit log
DO $$ BEGIN RAISE NOTICE 'init-60 sec 7 ai_audit_log start'; END $$;

CREATE TABLE IF NOT EXISTS ai_audit_log (
    id                  BIGSERIAL    PRIMARY KEY,
    trace_id            VARCHAR(64)  NOT NULL,
    skill_code          VARCHAR(64)  NOT NULL,
    user_id             BIGINT,
    user_type           VARCHAR(16),
    session_id          VARCHAR(64),
    prompt_chars        INTEGER     NOT NULL DEFAULT 0,
    response_chars      INTEGER     NOT NULL DEFAULT 0,
    prompt_tokens_est   INTEGER     NOT NULL DEFAULT 0,
    completion_tokens   INTEGER     NOT NULL DEFAULT 0,
    total_tokens        INTEGER     NOT NULL DEFAULT 0,
    model_used          VARCHAR(64),
    latency_ms          INTEGER     NOT NULL DEFAULT 0,
    success             BOOLEAN      NOT NULL,
    error_code          INTEGER,
    error_message       VARCHAR(512),
    invoked_at          TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    status              SMALLINT     NOT NULL DEFAULT 1
                        CHECK (status IN (0, 1)),
    deleted             SMALLINT     NOT NULL DEFAULT 0
                        CHECK (deleted IN (0, 1)),
    create_time         TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    update_time         TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    CONSTRAINT ai_audit_log_success_chk CHECK (success IN (true, false)),
    CONSTRAINT ai_audit_log_tokens_chk  CHECK (total_tokens >= 0),
    CONSTRAINT ai_audit_log_latency_chk CHECK (latency_ms >= 0)
);

CREATE INDEX IF NOT EXISTS idx_ai_audit_trace_id    ON ai_audit_log(trace_id);
CREATE INDEX IF NOT EXISTS idx_ai_audit_skill_code  ON ai_audit_log(skill_code);
CREATE INDEX IF NOT EXISTS idx_ai_audit_user_id     ON ai_audit_log(user_id);
CREATE INDEX IF NOT EXISTS idx_ai_audit_invoked_at  ON ai_audit_log(invoked_at DESC);
CREATE INDEX IF NOT EXISTS idx_ai_audit_success     ON ai_audit_log(success, invoked_at DESC);

COMMENT ON TABLE  ai_audit_log                 IS 'AI audit log + Token usage';
COMMENT ON COLUMN ai_audit_log.trace_id        IS 'MDC traceId';
COMMENT ON COLUMN ai_audit_log.prompt_tokens_est IS 'estimated input token (TokenEstimator)';
COMMENT ON COLUMN ai_audit_log.completion_tokens  IS 'LLM response real token';
COMMENT ON COLUMN ai_audit_log.total_tokens     IS 'prompt + completion (billing core field)';

DO $$ BEGIN RAISE NOTICE 'init-60 AI meta tables OK (4 tables + 1 view)'; END $$;