-- 测试期专用：自动创建 ai_audit_log 表（避免依赖手工 psql）
-- 注：生产 DDL 在 main/resources/db/init.sql 中，结构必须保持一致

CREATE TABLE IF NOT EXISTS ai_audit_log (
    id                  BIGSERIAL    PRIMARY KEY,
    trace_id            VARCHAR(64)  NOT NULL,
    skill_code          VARCHAR(64)  NOT NULL,
    user_id             BIGINT,
    guest_id            VARCHAR(64),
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
    invoked_at          TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_ai_audit_trace_id    ON ai_audit_log(trace_id);
CREATE INDEX IF NOT EXISTS idx_ai_audit_skill_code  ON ai_audit_log(skill_code);
CREATE INDEX IF NOT EXISTS idx_ai_audit_user_id     ON ai_audit_log(user_id);
CREATE INDEX IF NOT EXISTS idx_ai_audit_invoked_at  ON ai_audit_log(invoked_at DESC);
