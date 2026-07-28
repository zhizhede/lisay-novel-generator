-- ============================================================
-- init-130-ai-chat-tables.sql
-- AI 对话系统表（P3 Day 3 client-ui 持久化 + 记忆，2026-07-29）
--
-- 三张表：
-- 1. ai_chat_session  - 会话元数据（标题、模型、统计）
-- 2. ai_chat_message  - 消息历史（user/assistant/tool，含 tokens 统计）
-- 3. ai_memory        - 长期记忆（带 vector(1536)，RAG 检索用）
--
-- 配合：
-- - Redis（短期上下文，TTL 1h）
-- - pgvector extension（已安装）
-- - @Tool 注解 + Function Calling
-- ============================================================

-- ---------- 1. ai_chat_session ----------
CREATE TABLE IF NOT EXISTS ai_chat_session (
    id              BIGINT PRIMARY KEY,
    user_id         BIGINT NOT NULL,
    user_type       VARCHAR(16) NOT NULL DEFAULT 'CLIENT',
    title           VARCHAR(256) NOT NULL DEFAULT '新对话',
    summary         TEXT,
    model_code      VARCHAR(64) NOT NULL,
    message_count   INT NOT NULL DEFAULT 0,
    last_message_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    status          SMALLINT NOT NULL DEFAULT 1,           -- 1=进行中 2=已归档 0=已删除
    create_time     TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    update_time     TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    created_by      BIGINT,
    updated_by      BIGINT,
    deleted         SMALLINT NOT NULL DEFAULT 0,
    version         INT NOT NULL DEFAULT 0
);
COMMENT ON TABLE ai_chat_session IS 'AI 对话会话元数据（持久化）';
COMMENT ON COLUMN ai_chat_session.user_type IS 'ADMIN/CLIENT/SYSTEM';
COMMENT ON COLUMN ai_chat_session.status IS '1=进行中 2=已归档 0=已删除';
CREATE INDEX IF NOT EXISTS idx_ai_chat_session_user ON ai_chat_session (user_id, last_message_at DESC) WHERE deleted = 0;
CREATE INDEX IF NOT EXISTS idx_ai_chat_session_model ON ai_chat_session (model_code) WHERE deleted = 0;

-- ---------- 2. ai_chat_message ----------
CREATE TABLE IF NOT EXISTS ai_chat_message (
    id              BIGINT PRIMARY KEY,
    session_id      BIGINT NOT NULL,
    role            VARCHAR(16) NOT NULL,                   -- user / assistant / system / tool
    content         TEXT NOT NULL,
    tool_name       VARCHAR(64),                            -- role=tool 时记录被调用的 tool 名称
    tool_call_id    VARCHAR(64),                            -- role=tool 时记录 LLM 的 tool_call_id
    tool_calls      JSONB,                                  -- role=assistant 时记录 LLM 决策调用的 tool 列表
    used_model      VARCHAR(64),
    prompt_tokens   INT,
    completion_tokens INT,
    total_tokens    INT,
    latency_ms      INT,
    finish_reason   VARCHAR(32),
    error_code      INT,
    error_message   VARCHAR(1024),
    create_time     TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    update_time     TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    created_by      BIGINT,
    updated_by      BIGINT,
    deleted         SMALLINT NOT NULL DEFAULT 0,
    version         INT NOT NULL DEFAULT 0
);
COMMENT ON TABLE ai_chat_message IS 'AI 对话消息历史（持久化）';
COMMENT ON COLUMN ai_chat_message.role IS 'user / assistant / system / tool';
COMMENT ON COLUMN ai_chat_message.tool_calls IS 'LLM 决策调用的 tool 列表（JSONB）';
CREATE INDEX IF NOT EXISTS idx_ai_chat_message_session_time ON ai_chat_message (session_id, create_time) WHERE deleted = 0;

-- ---------- 3. ai_memory（长期记忆 + RAG 向量检索）----------
CREATE TABLE IF NOT EXISTS ai_memory (
    id              BIGINT PRIMARY KEY,
    user_id         BIGINT NOT NULL,
    memory_type     VARCHAR(32) NOT NULL,                   -- FACT/PREFERENCE/CONTEXT/SUMMARY
    content         TEXT NOT NULL,
    embedding       vector(1536),                           -- OpenAI text-embedding-3-small 维度
    source_session_id BIGINT,
    source_message_id BIGINT,
    importance      SMALLINT NOT NULL DEFAULT 5,            -- 1~10，提取记忆时评估重要性
    expires_at      TIMESTAMPTZ,                            -- 可选：过期时间（如会话级记忆 7 天后过期）
    create_time     TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    update_time     TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    created_by      BIGINT,
    updated_by      BIGINT,
    deleted         SMALLINT NOT NULL DEFAULT 0,
    version         INT NOT NULL DEFAULT 0
);
COMMENT ON TABLE ai_memory IS 'AI 长期记忆 + RAG 向量检索（pgvector）';
COMMENT ON COLUMN ai_memory.memory_type IS 'FACT 事实 / PREFERENCE 偏好 / CONTEXT 上下文 / SUMMARY 摘要';
COMMENT ON COLUMN ai_memory.embedding IS '向量化（OpenAI text-embedding-3-small, 1536 维）';
-- 向量索引（HNSW 适合中小规模）
CREATE INDEX IF NOT EXISTS idx_ai_memory_user ON ai_memory (user_id, create_time DESC) WHERE deleted = 0;
CREATE INDEX IF NOT EXISTS idx_ai_memory_embedding ON ai_memory USING hnsw (embedding vector_cosine_ops);

-- 同步执行（应用启动时会自动检测）
-- ALTER TABLE ai_chat_session ADD COLUMN IF NOT EXISTS version INT NOT NULL DEFAULT 0;
-- ALTER TABLE ai_chat_message ADD COLUMN IF NOT EXISTS version INT NOT NULL DEFAULT 0;
-- ALTER TABLE ai_memory ADD COLUMN IF NOT EXISTS version INT NOT NULL DEFAULT 0;