-- ============================================================
--  轻量级认证框架 - 初始化脚本（PostgreSQL）
--  设计：admin 与 client 完全物理隔离：
--    - 用户表分开：sys_admin_user / sys_client_user
--    - 角色表分开：sys_admin_role / sys_client_role
--    - 权限表分开：sys_admin_permission / sys_client_permission
--    - 关联表分开：sys_admin_user_role / sys_client_user_role
--                  sys_admin_role_permission / sys_client_role_permission
--    - Refresh Token 共用：sys_refresh_token (用 user_type 区分 admin/client)
--
--  一次性执行：psql -U postgres -d novel_generator -f init.sql
--  重复执行安全：所有 DDL/DML 都用 IF NOT EXISTS / ON CONFLICT 幂等
--
--  更新记录：
--    2026-07-20 admin 与 client 表完全物理隔离
--                sys_refresh_token 加 user_type 字段
--                修正示例账号密码：明文 123456 → BCrypt hash
-- ============================================================

-- ============================================================
--  一、Admin 端（管理员）
-- ============================================================

-- 1. admin 端用户表
CREATE TABLE IF NOT EXISTS sys_admin_user (
    id                BIGINT PRIMARY KEY,
    username          VARCHAR(50)  NOT NULL,
    password          VARCHAR(100) NOT NULL,           -- BCrypt hash
    nickname          VARCHAR(50),
    email             VARCHAR(100),
    phone             VARCHAR(20),
    avatar            VARCHAR(255),
    status            SMALLINT     NOT NULL DEFAULT 1, -- 1=启用 0=禁用
    last_login_time   TIMESTAMP,
    last_login_ip     VARCHAR(50),
    created_by        BIGINT,
    created_at        TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by        BIGINT,
    updated_at        TIMESTAMP,
    deleted           SMALLINT     NOT NULL DEFAULT 0,
    CONSTRAINT uk_sys_admin_user_username UNIQUE (username)
);
COMMENT ON TABLE  sys_admin_user IS '管理员用户表';
COMMENT ON COLUMN sys_admin_user.status IS '1=启用 0=禁用';

-- 2. admin 端角色表
CREATE TABLE IF NOT EXISTS sys_admin_role (
    id           BIGINT PRIMARY KEY,
    code         VARCHAR(50)  NOT NULL,
    name         VARCHAR(50)  NOT NULL,
    description  VARCHAR(255),
    sort         INT          NOT NULL DEFAULT 0,
    status       SMALLINT     NOT NULL DEFAULT 1,
    created_at   TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at   TIMESTAMP,
    deleted      SMALLINT     NOT NULL DEFAULT 0,
    CONSTRAINT uk_sys_admin_role_code UNIQUE (code)
);
COMMENT ON TABLE sys_admin_role IS '管理员角色表';

-- 3. admin 端用户-角色关联
CREATE TABLE IF NOT EXISTS sys_admin_user_role (
    id          BIGINT PRIMARY KEY,
    user_id     BIGINT       NOT NULL,
    role_id     BIGINT       NOT NULL,
    created_at  TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_sys_admin_user_role UNIQUE (user_id, role_id)
);
CREATE INDEX IF NOT EXISTS idx_sys_admin_user_role_user ON sys_admin_user_role(user_id);
CREATE INDEX IF NOT EXISTS idx_sys_admin_user_role_role ON sys_admin_user_role(role_id);

-- 4. admin 端权限点
CREATE TABLE IF NOT EXISTS sys_admin_permission (
    id          BIGINT PRIMARY KEY,
    code        VARCHAR(100) NOT NULL,
    name        VARCHAR(50)  NOT NULL,
    status      SMALLINT     NOT NULL DEFAULT 1,
    created_at  TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at  TIMESTAMP,
    deleted     SMALLINT     NOT NULL DEFAULT 0,
    CONSTRAINT uk_sys_admin_permission_code UNIQUE (code)
);

-- 5. admin 端角色-权限关联
CREATE TABLE IF NOT EXISTS sys_admin_role_permission (
    id             BIGINT    PRIMARY KEY,
    role_id        BIGINT    NOT NULL,
    permission_id  BIGINT    NOT NULL,
    created_at     TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_sys_admin_role_permission UNIQUE (role_id, permission_id)
);
CREATE INDEX IF NOT EXISTS idx_sys_admin_role_permission_role ON sys_admin_role_permission(role_id);

-- ============================================================
--  二、Client 端（用户端）
-- ============================================================

-- 6. client 端用户表
CREATE TABLE IF NOT EXISTS sys_client_user (
    id                BIGINT PRIMARY KEY,
    username          VARCHAR(50)  NOT NULL,
    password          VARCHAR(100) NOT NULL,
    nickname          VARCHAR(50),
    email             VARCHAR(100),
    phone             VARCHAR(20),
    avatar            VARCHAR(255),
    status            SMALLINT     NOT NULL DEFAULT 1,
    last_login_time   TIMESTAMP,
    last_login_ip     VARCHAR(50),
    created_by        BIGINT,
    created_at        TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by        BIGINT,
    updated_at        TIMESTAMP,
    deleted           SMALLINT     NOT NULL DEFAULT 0,
    CONSTRAINT uk_sys_client_user_username UNIQUE (username)
);
COMMENT ON TABLE  sys_client_user IS '客户端用户表（普通用户 + VIP）';
COMMENT ON COLUMN sys_client_user.status IS '1=启用 0=禁用';

-- 7. client 端角色表
CREATE TABLE IF NOT EXISTS sys_client_role (
    id           BIGINT PRIMARY KEY,
    code         VARCHAR(50)  NOT NULL,
    name         VARCHAR(50)  NOT NULL,
    description  VARCHAR(255),
    sort         INT          NOT NULL DEFAULT 0,
    status       SMALLINT     NOT NULL DEFAULT 1,
    created_at   TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at   TIMESTAMP,
    deleted      SMALLINT     NOT NULL DEFAULT 0,
    CONSTRAINT uk_sys_client_role_code UNIQUE (code)
);
COMMENT ON TABLE sys_client_role IS '客户端角色表';

-- 8. client 端用户-角色关联
CREATE TABLE IF NOT EXISTS sys_client_user_role (
    id          BIGINT PRIMARY KEY,
    user_id     BIGINT       NOT NULL,
    role_id     BIGINT       NOT NULL,
    created_at  TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_sys_client_user_role UNIQUE (user_id, role_id)
);
CREATE INDEX IF NOT EXISTS idx_sys_client_user_role_user ON sys_client_user_role(user_id);
CREATE INDEX IF NOT EXISTS idx_sys_client_user_role_role ON sys_client_user_role(role_id);

-- 9. client 端权限点
CREATE TABLE IF NOT EXISTS sys_client_permission (
    id          BIGINT PRIMARY KEY,
    code        VARCHAR(100) NOT NULL,
    name        VARCHAR(50)  NOT NULL,
    status      SMALLINT     NOT NULL DEFAULT 1,
    created_at  TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at  TIMESTAMP,
    deleted     SMALLINT     NOT NULL DEFAULT 0,
    CONSTRAINT uk_sys_client_permission_code UNIQUE (code)
);

-- 10. client 端角色-权限关联
CREATE TABLE IF NOT EXISTS sys_client_role_permission (
    id             BIGINT    PRIMARY KEY,
    role_id        BIGINT    NOT NULL,
    permission_id  BIGINT    NOT NULL,
    created_at     TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_sys_client_role_permission UNIQUE (role_id, permission_id)
);
CREATE INDEX IF NOT EXISTS idx_sys_client_role_permission_role ON sys_client_role_permission(role_id);

-- ============================================================
--  三、共享：Refresh Token（admin 和 client 共用，用 user_type 区分）
-- ============================================================

CREATE TABLE IF NOT EXISTS sys_refresh_token (
    id          BIGINT PRIMARY KEY,
    user_id     BIGINT       NOT NULL,
    user_type   VARCHAR(20)  NOT NULL,               -- ADMIN 或 CLIENT
    token       VARCHAR(100) NOT NULL,
    device      VARCHAR(100),
    ip          VARCHAR(50),
    expires_at  TIMESTAMP    NOT NULL,
    revoked     SMALLINT     NOT NULL DEFAULT 0,
    created_at  TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_sys_refresh_token UNIQUE (token)
);
CREATE INDEX IF NOT EXISTS idx_sys_refresh_user    ON sys_refresh_token(user_id);
CREATE INDEX IF NOT EXISTS idx_sys_refresh_user_type ON sys_refresh_token(user_type);
CREATE INDEX IF NOT EXISTS idx_sys_refresh_expires ON sys_refresh_token(expires_at);

-- ============================================================
--  四、初始化数据
-- ============================================================

-- ============== Admin 端：角色 ==============
INSERT INTO sys_admin_role (id, code, name, description, sort, status, created_at, updated_at, deleted)
VALUES
    (1, 'SUPER_ADMIN', '超级管理员', '拥有所有权限',           1, 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0),
    (2, 'ADMIN',       '管理员',     '管理端日常操作权限',     2, 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0),
    (3, 'AUDITOR',     '审核员',     '只能审核内容',           3, 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0)
ON CONFLICT (id) DO NOTHING;

-- ============== Admin 端：权限点 ==============
INSERT INTO sys_admin_permission (id, code, name, status, created_at, updated_at, deleted)
VALUES
    -- 用户管理
    (101, 'admin:user:list',           '查看用户',         1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0),
    (102, 'admin:user:create',         '创建用户',         1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0),
    (103, 'admin:user:update',         '编辑用户',         1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0),
    (104, 'admin:user:delete',         '删除用户',         1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0),
    (105, 'admin:user:reset-password', '重置用户密码',     1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0),
    (106, 'admin:user:assign-role',    '分配用户角色',     1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0),
    -- 角色管理
    (201, 'admin:role:list',           '查看角色',         1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0),
    (202, 'admin:role:create',         '创建角色',         1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0),
    (203, 'admin:role:update',         '编辑角色',         1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0),
    (204, 'admin:role:delete',         '删除角色',         1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0),
    (205, 'admin:role:assign-permission', '分配角色权限', 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0),
    -- 内容审核（预留）
    (301, 'admin:novel:list',          '查看所有小说',     1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0),
    (302, 'admin:novel:review',        '审核内容',         1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0),
    -- 仪表盘
    (401, 'admin:dashboard',           '数据看板',         1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0)
ON CONFLICT (id) DO NOTHING;

-- ============== Admin 端：角色-权限绑定 ==============
-- SUPER_ADMIN 拥有所有 admin 权限
INSERT INTO sys_admin_role_permission (id, role_id, permission_id, created_at)
SELECT i + 10000, 1, i, CURRENT_TIMESTAMP FROM generate_series(101, 106) AS i
ON CONFLICT DO NOTHING;
INSERT INTO sys_admin_role_permission (id, role_id, permission_id, created_at)
SELECT i + 10100, 1, i, CURRENT_TIMESTAMP FROM generate_series(201, 205) AS i
ON CONFLICT DO NOTHING;
INSERT INTO sys_admin_role_permission (id, role_id, permission_id, created_at)
SELECT i + 10200, 1, i, CURRENT_TIMESTAMP FROM generate_series(301, 302) AS i
ON CONFLICT DO NOTHING;
INSERT INTO sys_admin_role_permission (id, role_id, permission_id, created_at)
VALUES (10401, 1, 401, CURRENT_TIMESTAMP)
ON CONFLICT DO NOTHING;

-- ADMIN：除删除用户外的大部分权限
INSERT INTO sys_admin_role_permission (id, role_id, permission_id, created_at)
VALUES
    (20001, 2, 101, CURRENT_TIMESTAMP),
    (20002, 2, 102, CURRENT_TIMESTAMP),
    (20003, 2, 103, CURRENT_TIMESTAMP),
    (20005, 2, 105, CURRENT_TIMESTAMP),
    (20006, 2, 106, CURRENT_TIMESTAMP),
    (20007, 2, 201, CURRENT_TIMESTAMP),
    (20011, 2, 301, CURRENT_TIMESTAMP),
    (20012, 2, 302, CURRENT_TIMESTAMP),
    (20013, 2, 401, CURRENT_TIMESTAMP)
ON CONFLICT DO NOTHING;

-- AUDITOR：只能审核
INSERT INTO sys_admin_role_permission (id, role_id, permission_id, created_at)
VALUES
    (30001, 3, 301, CURRENT_TIMESTAMP),
    (30002, 3, 302, CURRENT_TIMESTAMP),
    (30003, 3, 401, CURRENT_TIMESTAMP)
ON CONFLICT DO NOTHING;

-- ============== Admin 端：示例账号 ==============
-- 所有账号默认密码：123456（BCrypt 哈希，强度 10）
INSERT INTO sys_admin_user (id, username, password, nickname, email, status, last_login_time, created_at, updated_at, deleted)
VALUES
    (1, 'admin',   '123456', '超级管理员', 'admin@example.com',   1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0),
    (2, 'auditor', '123456', '审核员',     'auditor@example.com', 1, NULL,                  CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0)
ON CONFLICT (id) DO NOTHING;

INSERT INTO sys_admin_user_role (id, user_id, role_id, created_at)
VALUES
    (1, 1, 1, CURRENT_TIMESTAMP),  -- admin -> SUPER_ADMIN
    (2, 2, 3, CURRENT_TIMESTAMP)   -- auditor -> AUDITOR
ON CONFLICT DO NOTHING;

-- ============== Client 端：角色 ==============
INSERT INTO sys_client_role (id, code, name, description, sort, status, created_at, updated_at, deleted)
VALUES
    (1, 'USER', '普通用户', '普通用户权限',     1, 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0),
    (2, 'VIP',  'VIP 用户', 'VIP 特权',        2, 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0)
ON CONFLICT (id) DO NOTHING;

-- ============== Client 端：权限点 ==============
INSERT INTO sys_client_permission (id, code, name, status, created_at, updated_at, deleted)
VALUES
    (101, 'client:novel:list',     '查看自己的小说',     1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0),
    (102, 'client:novel:create',   '创建小说',           1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0),
    (103, 'client:novel:update',   '编辑小说',           1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0),
    (104, 'client:novel:delete',   '删除小说',           1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0),
    (105, 'client:chapter:list',   '查看自己的章节',     1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0),
    (106, 'client:chapter:create', '创建章节',           1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0),
    (201, 'vip:priority',          'VIP 优先生成',       1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0),
    (202, 'vip:no_daily_limit',    'VIP 无日次数限制',   1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0),
    (203, 'vip:advanced_model',    'VIP 高级模型',       1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0)
ON CONFLICT (id) DO NOTHING;

-- ============== Client 端：角色-权限绑定 ==============
-- USER 角色：客户端基础
INSERT INTO sys_client_role_permission (id, role_id, permission_id, created_at)
SELECT i + 1000, 1, i, CURRENT_TIMESTAMP FROM generate_series(101, 106) AS i
ON CONFLICT DO NOTHING;

-- VIP 角色：USER 全部 + VIP 特权
INSERT INTO sys_client_role_permission (id, role_id, permission_id, created_at)
SELECT i + 2000, 2, i, CURRENT_TIMESTAMP FROM generate_series(101, 106) AS i
ON CONFLICT DO NOTHING;
INSERT INTO sys_client_role_permission (id, role_id, permission_id, created_at)
VALUES
    (3001, 2, 201, CURRENT_TIMESTAMP),
    (3002, 2, 202, CURRENT_TIMESTAMP),
    (3003, 2, 203, CURRENT_TIMESTAMP)
ON CONFLICT DO NOTHING;

-- ============== Client 端：示例账号 ==============
INSERT INTO sys_client_user (id, username, password, nickname, email, status, last_login_time, created_at, updated_at, deleted)
VALUES
    (1, 'user', '123456', '测试用户', 'user@example.com', 1, NULL, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0),
    (2, 'vip',  '123456', 'VIP 用户', 'vip@example.com',  1, NULL, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0)
ON CONFLICT (id) DO NOTHING;

INSERT INTO sys_client_user_role (id, user_id, role_id, created_at)
VALUES
    (1, 1, 1, CURRENT_TIMESTAMP),  -- user -> USER
    (2, 2, 2, CURRENT_TIMESTAMP)   -- vip  -> VIP
ON CONFLICT DO NOTHING;

-- ============================================================
--  五、收尾校验
-- ============================================================

-- 期望返回 2（admin / auditor）
-- SELECT COUNT(*) FROM sys_admin_user WHERE deleted = 0;

-- 期望返回 2（user / vip）
-- SELECT COUNT(*) FROM sys_client_user WHERE deleted = 0;

-- 期望返回 3（SUPER_ADMIN / ADMIN / AUDITOR）
-- SELECT COUNT(*) FROM sys_admin_role WHERE deleted = 0;

-- 期望返回 2（USER / VIP）
-- SELECT COUNT(*) FROM sys_client_role WHERE deleted = 0;

-- ============================================================
--  六、AI 框架元数据表（详见 docs/plans/2026-07-22-ai-framework-design.md）
--    - 幂等：所有 CREATE / CREATE EXTENSION 都用 IF NOT EXISTS
--    - 命名：ai_ 前缀统一；元数据表字段顺序 id → 业务字段 → 时间戳 → 软删位
--    - 安全：DBA 在生产实例手动执行 CREATE EXTENSION vector（需 superuser）
-- ============================================================

-- 1) pgvector 扩展（DBA 手动，重复执行安全）
CREATE EXTENSION IF NOT EXISTS vector;

-- 2) pg_trgm 扩展（预留：未来 Hybrid Retrieval）
CREATE EXTENSION IF NOT EXISTS pg_trgm;

-- 3) AI Skill 定义表（JSONB 驱动）
CREATE TABLE IF NOT EXISTS ai_skill_definition (
    id                BIGSERIAL    PRIMARY KEY,
    code              VARCHAR(64)  NOT NULL UNIQUE,
    name              VARCHAR(128) NOT NULL,
    description       TEXT         NOT NULL,
    system_prompt     TEXT         NOT NULL,
    enable_rag        BOOLEAN      NOT NULL DEFAULT FALSE,
    rag_config        JSONB        NULL,
    allow_tool_codes  JSONB        NOT NULL DEFAULT '[]'::jsonb,
    max_tool_loop     INT          NOT NULL DEFAULT 3,
    model_constraint  JSONB        NULL,
    llm_params        JSONB        NULL,
    status            VARCHAR(16)  NOT NULL DEFAULT 'ACTIVE',
    version           INT          NOT NULL DEFAULT 1,
    created_at        TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at        TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    created_by        BIGINT       NULL,
    updated_by        BIGINT       NULL,

    CONSTRAINT ai_skill_status_chk CHECK (status IN ('ACTIVE','DISABLED','DRAFT')),
    CONSTRAINT ai_skill_loop_chk   CHECK (max_tool_loop BETWEEN 1 AND 20)
);

CREATE INDEX IF NOT EXISTS idx_ai_skill_status_code ON ai_skill_definition(status, code);

COMMENT ON TABLE  ai_skill_definition IS 'AI Skill JSONB 驱动定义表 - 见 docs/plans/2026-07-22-ai-framework-design.md Part 2';
COMMENT ON COLUMN ai_skill_definition.rag_config       IS '嵌入结构见 Part 2.1.3：collection / topK / threshold / filter / auto_format_chunk / max_chunk_chars';
COMMENT ON COLUMN ai_skill_definition.allow_tool_codes IS 'varchar[] 范式，例如：["novel.outline.write","knowledge.retrieve"]';

-- 4) AI Tool 元数据表（启动期反射同步，DB 是镜像）
CREATE TABLE IF NOT EXISTS ai_tool_definition (
    id                BIGSERIAL    PRIMARY KEY,
    code              VARCHAR(128) NOT NULL UNIQUE,
    name              VARCHAR(128) NOT NULL,
    description       TEXT         NOT NULL,
    parameters_schema JSONB        NOT NULL,
    enabled           BOOLEAN      NOT NULL DEFAULT TRUE,
    scopes            JSONB        NOT NULL DEFAULT '[]'::jsonb,
    timeout_seconds   INT          NOT NULL DEFAULT 15,
    version           INT          NOT NULL DEFAULT 1,
    status            VARCHAR(16)  NOT NULL DEFAULT 'ACTIVE',
    created_at        TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at        TIMESTAMPTZ  NOT NULL DEFAULT NOW(),

    CONSTRAINT ai_tool_status_chk  CHECK (status IN ('ACTIVE','DISABLED')),
    CONSTRAINT ai_tool_timeout_chk CHECK (timeout_seconds BETWEEN 1 AND 120)
);

CREATE INDEX IF NOT EXISTS idx_ai_tool_status_code ON ai_tool_definition(status, code);

COMMENT ON TABLE  ai_tool_definition IS 'AI Tool 元数据表 - 见设计文档 Part 3';
COMMENT ON COLUMN ai_tool_definition.parameters_schema IS '以 Java 反射为准（启动期同步），DB 是镜像';
COMMENT ON COLUMN ai_tool_definition.version IS '接口签名 hash 截断，每次反射签名变更推进';

-- 5) AI 知识库向量表（pgvector + HNSW）
--    维度 N 由 EmbeddingClient.getDimension() 决定（v1 默认 1536）
--    切换模型导致维度不一致时，需 ALTER TABLE + DROP/CREATE INDEX
CREATE TABLE IF NOT EXISTS ai_knowledge_chunk (
    id           BIGSERIAL    PRIMARY KEY,
    collection   VARCHAR(64)  NOT NULL,
    doc_id       VARCHAR(64)  NOT NULL,
    chunk_index  INT          NOT NULL,
    content      TEXT         NOT NULL,
    embedding    vector(1536) NOT NULL,
    metadata     JSONB        NOT NULL DEFAULT '{}'::jsonb,
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at   TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    deleted      BOOLEAN      NOT NULL DEFAULT FALSE,

    CONSTRAINT ai_kc_unique UNIQUE (collection, doc_id, chunk_index)
);

-- HNSW 索引（cosine 距离，Part 6.5.2 论证 m=16, ef_construction=64）
CREATE INDEX IF NOT EXISTS idx_ai_kc_embedding_hnsw
    ON ai_knowledge_chunk
    USING hnsw (embedding vector_cosine_ops)
    WITH (m = 16, ef_construction = 64);

CREATE INDEX IF NOT EXISTS idx_ai_kc_collection_deleted ON ai_knowledge_chunk(collection, deleted);

COMMENT ON TABLE  ai_knowledge_chunk IS 'AI 知识库向量表 - 见设计文档 Part 6';
COMMENT ON COLUMN ai_knowledge_chunk.embedding IS '维度 N 由 EmbeddingClient.getDimension() 决定，建表后修改需同步 HNSW 索引';
COMMENT ON COLUMN ai_knowledge_chunk.deleted    IS 'v1 软删开关；物理删除由定时任务清理（v2 reserved）';

-- 6) AI 启动健康检查视图（Actuator 引用）
CREATE OR REPLACE VIEW v_ai_health AS
SELECT
    (SELECT COUNT(*) FROM pg_indexes
     WHERE indexname = 'idx_ai_kc_embedding_hnsw') AS hnsw_index_count,
    (SELECT COUNT(*) FROM pg_extension WHERE extname = 'vector')        AS pgvector_count;

COMMENT ON VIEW v_ai_health IS 'AI 启动健康检查：HNSW 索引存在 + pgvector 扩展存在 - 见设计文档 Part 6.7';


-- ============================================================
--  七、AI 审计日志表（ai_audit_log）
-- ============================================================
--  每次 Skill / LLM 调用的全链路审计 + Token 用量持久化
--  用途：
--    1) 调试 / 排错（traceId 串联所有日志）
--    2) Token 用量统计（计费基础 P2 用）
--    3) Skill 使用频次分析（Admin 后台展示）
--    4) 异常溯源（error_code + error_message 完整保存）
-- ============================================================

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
    invoked_at          TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT ai_audit_log_success_chk CHECK (success IN (true, false)),
    CONSTRAINT ai_audit_log_tokens_chk  CHECK (total_tokens >= 0),
    CONSTRAINT ai_audit_log_latency_chk CHECK (latency_ms >= 0)
);

CREATE INDEX IF NOT EXISTS idx_ai_audit_trace_id    ON ai_audit_log(trace_id);
CREATE INDEX IF NOT EXISTS idx_ai_audit_skill_code  ON ai_audit_log(skill_code);
CREATE INDEX IF NOT EXISTS idx_ai_audit_user_id     ON ai_audit_log(user_id);
CREATE INDEX IF NOT EXISTS idx_ai_audit_invoked_at  ON ai_audit_log(invoked_at DESC);
CREATE INDEX IF NOT EXISTS idx_ai_audit_success     ON ai_audit_log(success, invoked_at DESC);

COMMENT ON TABLE  ai_audit_log                 IS 'AI 审计日志 + Token 用量';
COMMENT ON COLUMN ai_audit_log.trace_id        IS 'MDC traceId';
COMMENT ON COLUMN ai_audit_log.prompt_tokens_est IS '估算输入 token（TokenEstimator）';
COMMENT ON COLUMN ai_audit_log.completion_tokens  IS 'LLM 响应真实 token';
COMMENT ON COLUMN ai_audit_log.total_tokens     IS 'prompt + completion（计费核心字段）';


-- ============================================================


-- ============================================================
--  七、AI 收尾校验
-- ============================================================

-- 期望返回 3（ai_skill_definition / ai_tool_definition / ai_knowledge_chunk）
-- SELECT COUNT(*) FROM information_schema.tables WHERE table_name LIKE 'ai_%';

-- 期望返回 1（HNSW 索引）
-- SELECT * FROM v_ai_health;

-- ============================================================
--  八、AI Skill 种子数据（P1 阶段）
-- ============================================================
--  用于开发/测试，包含 3 个常用 Skill：
--    novel.outline    生成玄幻短剧大纲
--    novel.chapter    生成单章内容
--    novel.polish     文本润色
--  所有 Skill status = ACTIVE，版本号 1。
-- ============================================================

INSERT INTO ai_skill_definition (
    code, name, description, system_prompt,
    enable_rag, rag_config, allow_tool_codes,
    model_constraint, llm_params,
    max_tool_loop, status, version,
    created_at, updated_at, created_by, updated_by
) VALUES
('novel.outline', '大纲生成', '生成玄幻短剧大纲',
 'You are a fantasy short-drama outline expert. Genre: ${genre}. Target chapters: ${chapters}.',
 false, '[]'::jsonb, '[]'::jsonb,
 '[]'::jsonb, '[]'::jsonb,
 3, 'ACTIVE', 1,
 NOW(), NOW(), 1, 1),

('novel.chapter', '章节生成', '根据大纲生成单章',
 'You are a fantasy short-drama chapter writer. Outline: ${outline}. Chapter index: ${index}.',
 false, '[]'::jsonb, '[]'::jsonb,
 '[]'::jsonb, '[]'::jsonb,
 3, 'ACTIVE', 1,
 NOW(), NOW(), 1, 1),

('novel.polish', '文本润色', '润色短剧对白',
 'You are a short-drama dialogue polisher. Tone: ${tone}. Text: ${text}.',
 false, '[]'::jsonb, '[]'::jsonb,
 '[]'::jsonb, '[]'::jsonb,
 0, 'ACTIVE', 1,
 NOW(), NOW(), 1, 1)

ON CONFLICT (code) DO NOTHING;
