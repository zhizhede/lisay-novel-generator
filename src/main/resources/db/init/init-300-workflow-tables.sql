-- ============================================================
--  init-300-workflow-tables.sql
--  P3 业务 - 工作流核心表
--
--  范围：6 大功能中的"工作流"+"半自动小说生成"
--  5 张核心表：
--    ① workflow_definition        工作流定义（模板/草稿）
--    ② workflow_instance          工作流实例（每次 start 启动一个实例）
--    ③ workflow_node_instance     节点实例（每个实例里每个节点的执行情况）
--    ④ workflow_node_review       节点评审记录（用户对 AI 产出的审批）
--    ⑤ workflow_node_chat_message 节点对话消息（用户与 AI 在节点内多轮对话）
--
--  设计要点：
--    - 全部继承 BaseAuditEntity 6 字段（init-95 触发器自动 update_time）
--    - 全部用 MyBatis-Plus @TableLogic 软删除（deleted=0/1）
--    - definition.code 全局唯一（partial unique WHERE deleted=0）
--    - instance.context / node.input / node.output / chat.tool_calls 全部 JSONB
--    - status 字段语义对齐规范（0=草稿/默认 1=运行中 2=已完成 3=失败 ...）
--
--  业务价值：
--    - 工作流是半自动小说生成的核心调度单元
--    - 节点级评审 + 节点级 chat 是用户参与 AI 生成的关键闭环
--    - 为现有小说全方位解析提供统一的"任务调度 + 状态追踪 + 审计"载体
--
--  执行：psql -d novel_generator -f src/main/resources/db/init/init-300-workflow-tables.sql
-- ============================================================

-- ------------------------------------------------------------
-- ① workflow_definition - 工作流定义（1 张）
-- ------------------------------------------------------------
-- 用途：定义一组有序节点（V1：线性列表；V2：DAG），是 workflow_instance 的模板
-- 设计：
--   - code 全局唯一（partial unique WHERE deleted=0，允许同 code 重命名 v1/v2）
--   - node_config：JSONB 数组，每个元素 {key, type, name, promptTemplate, dependsOn}
--   - status: 0=DRAFT 草稿 1=PUBLISHED 已发布 2=DEPRECATED 废弃
CREATE TABLE IF NOT EXISTS workflow_definition (
    id                  BIGINT PRIMARY KEY,                          -- Snowflake
    code                VARCHAR(64) NOT NULL,                       -- 业务 code（novel-outline-workflow/...）
    name                VARCHAR(128) NOT NULL,                       -- 定义名（"小说大纲生成流"）
    def_version         VARCHAR(32) NOT NULL DEFAULT '1.0.0',        -- 业务版本号（如 1.0.0）
    description         TEXT,                                        -- 描述

    -- 节点配置（JSONB 数组，每个元素 {key, type, name, dependsOn?, promptTemplate?}）
    -- type: GENERATE / HUMAN / REVIEW
    node_config         JSONB NOT NULL DEFAULT '[]'::jsonb,

    status              SMALLINT NOT NULL DEFAULT 1,                 -- 0=DRAFT 1=PUBLISHED 2=DEPRECATED
    scope_type          SMALLINT NOT NULL DEFAULT 0,                 -- 0=GLOBAL 1=PRIVATE
    owner_user_id       BIGINT,                                      -- PRIVATE 时 owner

    -- BaseAuditEntity 6 字段（含 version 乐观锁，BaseAuditEntity 自动维护，注意非业务版本号）
    deleted             SMALLINT NOT NULL DEFAULT 0,
    version             BIGINT NOT NULL DEFAULT 0,
    create_time         TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time         TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by          BIGINT,
    updated_by          BIGINT
);

COMMENT ON TABLE workflow_definition IS '工作流定义（节点编排模板）';
COMMENT ON COLUMN workflow_definition.code IS '业务 code（全局唯一，partial unique WHERE deleted=0）';
COMMENT ON COLUMN workflow_definition.def_version IS '业务版本号（如 1.0.0），与 BaseAuditEntity.version（乐观锁）含义不同';
COMMENT ON COLUMN workflow_definition.node_config IS 'JSONB 数组：[{key, type, name, dependsOn?, promptTemplate?}, ...]';
COMMENT ON COLUMN workflow_definition.status IS '0=DRAFT 1=PUBLISHED 2=DEPRECATED';
COMMENT ON COLUMN workflow_definition.version IS 'BaseAuditEntity 乐观锁版本号（由 MyBatis-Plus 自动维护，非业务版本号）';

CREATE UNIQUE INDEX IF NOT EXISTS uk_workflow_definition_scope_owner_code
    ON workflow_definition(scope_type, owner_user_id, code)
    WHERE deleted = 0;

CREATE INDEX IF NOT EXISTS idx_workflow_definition_status
    ON workflow_definition(status)
    WHERE deleted = 0;

CREATE INDEX IF NOT EXISTS idx_workflow_definition_node_config_gin
    ON workflow_definition USING GIN (node_config jsonb_path_ops);


-- ------------------------------------------------------------
-- ② workflow_instance - 工作流实例（1 张）
-- ------------------------------------------------------------
-- 用途：每次 start 一个 instance；记录"这次运行的整体状态 + 上下文"
-- 设计：
--   - definition_id + definition_version 形成历史快照（防止 def 改版回溯）
--   - context JSONB 跨节点共享（key-value store）
--   - status: 0=RUNNING 1=PAUSED 2=COMPLETED 3=FAILED 4=CANCELED
CREATE TABLE IF NOT EXISTS workflow_instance (
    id                  BIGINT PRIMARY KEY,                          -- Snowflake
    definition_id       BIGINT NOT NULL,                             -- 外键→workflow_definition.id
    definition_code     VARCHAR(64) NOT NULL,                       -- 冗余（便于查询 / 显示）
    definition_version  VARCHAR(32) NOT NULL,

    project_id          BIGINT,                                      -- 关联业务项目（NULL=独立任务）
    name                VARCHAR(255) NOT NULL,                       -- 实例名（用户给定或自动生成）

    status              SMALLINT NOT NULL DEFAULT 0,                 -- 0=RUNNING 1=PAUSED 2=COMPLETED 3=FAILED 4=CANCELED
    current_node_key    VARCHAR(64),                                 -- 当前活跃节点 key

    context             JSONB NOT NULL DEFAULT '{}'::jsonb,          -- 节点间共享数据

    started_by          BIGINT NOT NULL,                             -- 发起人 userId
    started_at          TIMESTAMP,                                   -- 实际开始时间
    finished_at         TIMESTAMP,                                   -- 实际结束时间
    error_message       TEXT,                                        -- 失败原因

    -- BaseAuditEntity 6 字段
    deleted             SMALLINT NOT NULL DEFAULT 0,
    version             BIGINT NOT NULL DEFAULT 0,
    create_time         TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time         TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by          BIGINT,
    updated_by          BIGINT
);

COMMENT ON TABLE workflow_instance IS '工作流实例（每次 start 创建一个）';
COMMENT ON COLUMN workflow_instance.status IS '0=RUNNING 1=PAUSED 2=COMPLETED 3=FAILED 4=CANCELED';
COMMENT ON COLUMN workflow_instance.context IS 'JSONB 跨节点共享上下文（key-value）';

CREATE INDEX IF NOT EXISTS idx_workflow_instance_definition
    ON workflow_instance(definition_id, deleted);

CREATE INDEX IF NOT EXISTS idx_workflow_instance_status
    ON workflow_instance(status)
    WHERE deleted = 0;

CREATE INDEX IF NOT EXISTS idx_workflow_instance_started_by
    ON workflow_instance(started_by)
    WHERE deleted = 0;

CREATE INDEX IF NOT EXISTS idx_workflow_instance_context_gin
    ON workflow_instance USING GIN (context jsonb_path_ops);


-- ------------------------------------------------------------
-- ③ workflow_node_instance - 节点实例（1 张）
-- ------------------------------------------------------------
-- 用途：每个 instance 里每个节点的执行情况
-- 设计：
--   - instance_id + node_key 联合唯一（同一 instance 不重复同 node_key）
--   - input/output JSONB 存储节点输入输出
--   - status: 0=PENDING 1=RUNNING 2=AWAITING_REVIEW 3=APPROVED 4=REJECTED 5=SKIPPED 6=COMPLETED 7=FAILED
CREATE TABLE IF NOT EXISTS workflow_node_instance (
    id                  BIGINT PRIMARY KEY,                          -- Snowflake
    instance_id         BIGINT NOT NULL,                             -- 外键→workflow_instance.id
    node_key            VARCHAR(64) NOT NULL,                        -- 节点 key（definition 中定义）
    node_type           SMALLINT NOT NULL,                           -- 0=GENERATE 1=HUMAN 2=REVIEW
    name                VARCHAR(128) NOT NULL,                       -- 节点名
    seq                 INT NOT NULL DEFAULT 0,                      -- 执行顺序

    status              SMALLINT NOT NULL DEFAULT 0,                 -- 见注释
    input               JSONB NOT NULL DEFAULT '{}'::jsonb,          -- 节点输入（来自 context + definition）
    output              TEXT,                                        -- 节点输出（AI 生成纯文本 / 用户填写内容）
    error_message       TEXT,                                        -- 失败原因

    started_at          TIMESTAMP,
    finished_at         TIMESTAMP,

    -- BaseAuditEntity 6 字段
    deleted             SMALLINT NOT NULL DEFAULT 0,
    version             BIGINT NOT NULL DEFAULT 0,
    create_time         TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time         TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by          BIGINT,
    updated_by          BIGINT
);

COMMENT ON TABLE workflow_node_instance IS '工作流节点实例（每次 instance 创建时按 definition.node_config 同步创建）';
COMMENT ON COLUMN workflow_node_instance.node_type IS '0=GENERATE（AI 生成） 1=HUMAN（人工填写） 2=REVIEW（人工审批节点内产物）';
COMMENT ON COLUMN workflow_node_instance.status IS '0=PENDING 1=RUNNING 2=AWAITING_REVIEW 3=APPROVED 4=REJECTED 5=SKIPPED 6=COMPLETED 7=FAILED';

CREATE UNIQUE INDEX IF NOT EXISTS uk_workflow_node_instance_key
    ON workflow_node_instance(instance_id, node_key)
    WHERE deleted = 0;

CREATE INDEX IF NOT EXISTS idx_workflow_node_instance_instance
    ON workflow_node_instance(instance_id, seq);

CREATE INDEX IF NOT EXISTS idx_workflow_node_instance_status
    ON workflow_node_instance(status)
    WHERE deleted = 0;

CREATE INDEX IF NOT EXISTS idx_workflow_node_instance_input_gin
    ON workflow_node_instance USING GIN (input jsonb_path_ops);

CREATE INDEX IF NOT EXISTS idx_workflow_node_instance_output_text
    ON workflow_node_instance (output)
    WHERE deleted = 0;


-- ------------------------------------------------------------
-- ④ workflow_node_review - 节点评审记录（1 张）
-- ------------------------------------------------------------
-- 用途：用户对 GENERATE 类型节点产物的评审历史（V1 简化：一节点一最新评审；保留全部历史）
-- 设计：
--   - decision: 0=APPROVED 1=REJECTED 2=REQUEST_CHANGES（请求修改）
--   - 同 node_instance 可有多个评审（不同时间），最新一条为准
CREATE TABLE IF NOT EXISTS workflow_node_review (
    id                  BIGINT PRIMARY KEY,                          -- Snowflake
    node_instance_id    BIGINT NOT NULL,                             -- 外键→workflow_node_instance.id
    instance_id         BIGINT NOT NULL,                             -- 冗余外键（不建 FK，但方便 JOIN 查询）

    decision            SMALLINT NOT NULL,                           -- 0=APPROVED 1=REJECTED 2=REQUEST_CHANGES
    comment             TEXT,                                        -- 评审意见

    reviewer_id         BIGINT NOT NULL,                             -- 评审人 userId
    reviewer_name       VARCHAR(64),                                 -- 冗余（便于显示）
    reviewed_at         TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,

    -- BaseAuditEntity 6 字段
    deleted             SMALLINT NOT NULL DEFAULT 0,
    version             BIGINT NOT NULL DEFAULT 0,
    create_time         TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time         TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by          BIGINT,
    updated_by          BIGINT
);

COMMENT ON TABLE workflow_node_review IS '工作流节点评审（用户对 AI 生成产物的审批历史）';
COMMENT ON COLUMN workflow_node_review.decision IS '0=APPROVED 1=REJECTED 2=REQUEST_CHANGES';

CREATE INDEX IF NOT EXISTS idx_workflow_node_review_node_instance
    ON workflow_node_review(node_instance_id, reviewed_at DESC)
    WHERE deleted = 0;

CREATE INDEX IF NOT EXISTS idx_workflow_node_review_instance
    ON workflow_node_review(instance_id);


-- ------------------------------------------------------------
-- ⑤ workflow_node_chat_message - 节点对话消息（1 张）
-- ------------------------------------------------------------
-- 用途：节点内用户与 AI 的多轮对话历史（V1 只对 GENERATE 类型节点启用）
-- 设计：
--   - role: 0=USER 1=ASSISTANT 2=SYSTEM
--   - tool_calls JSONB：记录 AI 调用了哪些 tool（与 ai_skill_invoke 调用串联）
--   - V1 不实现 token 用量统计，V2 可加 token_used 字段
CREATE TABLE IF NOT EXISTS workflow_node_chat_message (
    id                  BIGINT PRIMARY KEY,                          -- Snowflake
    node_instance_id    BIGINT NOT NULL,                             -- 外键→workflow_node_instance.id
    instance_id         BIGINT NOT NULL,                             -- 冗余

    role                SMALLINT NOT NULL,                           -- 0=USER 1=ASSISTANT 2=SYSTEM
    content             TEXT NOT NULL,                               -- 消息正文
    tool_calls          JSONB,                                       -- AI 调用 tool 的记录
    tool_call_id        VARCHAR(64),                                 -- 关联 ai_audit_log

    -- BaseAuditEntity 6 字段（消息创建后不再 update，所以只填 createTime + createdBy）
    deleted             SMALLINT NOT NULL DEFAULT 0,
    version             BIGINT NOT NULL DEFAULT 0,
    create_time         TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time         TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by          BIGINT,
    updated_by          BIGINT
);

COMMENT ON TABLE workflow_node_chat_message IS '工作流节点对话消息（用户与 AI 在节点内的多轮对话）';
COMMENT ON COLUMN workflow_node_chat_message.role IS '0=USER 1=ASSISTANT 2=SYSTEM';

CREATE INDEX IF NOT EXISTS idx_workflow_node_chat_node_instance
    ON workflow_node_chat_message(node_instance_id, create_time ASC)
    WHERE deleted = 0;

CREATE INDEX IF NOT EXISTS idx_workflow_node_chat_instance
    ON workflow_node_chat_message(instance_id);
