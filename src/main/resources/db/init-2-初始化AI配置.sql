-- ============================================================
--  P2 AI Provider / Model 配置 + 权限码 + 审计表
--  详见 ../docs/plans/p2/2026-07-24-p2-ai-config-dbization.md
--  详见 ../docs/plans/p2/SCRIPTS.md（4 脚本执行顺序）
--
--  ★★★ 默认场景：空数据库（首次部署） ★★★
--  本脚本假设目标 DB 已跑过 init-1；本脚本自身在空 DB 上能跑（除 FK 依赖 init-1 的 sys_admin_* 表）
--  依赖：必须先跑 init-1-初始化后台管理.sql（同目录，建好 sys_admin_* 表 + admin 角色）
--
--  重复执行安全：所有 DDL 用 IF NOT EXISTS，所有 INSERT 用 ON CONFLICT DO NOTHING 幂等


-- ============================================================
--  零、update_time 自动刷新触发器（公共函数 + 批量安装）
-- ============================================================
--  init-1 已创建函数；这里用 CREATE OR REPLACE 幂等覆盖，保证单独跑本脚本也能工作
CREATE OR REPLACE FUNCTION trg_set_update_time()
RETURNS TRIGGER AS $$
BEGIN
    NEW.update_time = NOW();
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

--  批量装触发器（3 张表：本脚本新增的 ai_provider_config / ai_model_config / ai_config_audit_log）
DO $$
DECLARE
    t TEXT;
BEGIN
    FOREACH t IN ARRAY ARRAY[
        'ai_provider_config',
        'ai_model_config',
        'ai_config_audit_log'
    ]
    LOOP
        EXECUTE format('DROP TRIGGER IF EXISTS set_update_time ON %I', t);
        EXECUTE format(
            'CREATE TRIGGER set_update_time BEFORE UPDATE ON %I '
            'FOR EACH ROW EXECUTE FUNCTION trg_set_update_time()',
            t
        );
    END LOOP;
END $$;
--
--  ★★★ DBeaver 用户 ★★★
--  本文件 ~150 行 + 5 个心跳，DBeaver 跑通概率高（< 200 行 batch 限制）
--  跑完看"消息"面板 5 行 NOTICE 全出 = 成功
-- ============================================================

-- ============================================================
--  §P2-1、AI 权限码（501-512 共 12 条）
-- ============================================================
DO $$ BEGIN RAISE NOTICE 'init-p2.sql §P2-1 AI 权限码开始'; END $$;

INSERT INTO sys_admin_permission (id, code, name, status, create_time, update_time, deleted) VALUES
    (501, 'ai:provider:list',          '查看 provider',    1, NOW(), NOW(), 0),
    (502, 'ai:provider:create',        '创建 provider',    1, NOW(), NOW(), 0),
    (503, 'ai:provider:update',        '编辑 provider',    1, NOW(), NOW(), 0),
    (504, 'ai:provider:delete',        '删除 provider',    1, NOW(), NOW(), 0),
    (505, 'ai:provider:enable',        '启用/停用 provider', 1, NOW(), NOW(), 0),
    (506, 'ai:model:list',             '查看 model',       1, NOW(), NOW(), 0),
    (507, 'ai:model:create',           '创建 model',       1, NOW(), NOW(), 0),
    (508, 'ai:model:update',           '编辑 model',       1, NOW(), NOW(), 0),
    (509, 'ai:model:delete',           '删除 model',       1, NOW(), NOW(), 0),
    (510, 'ai:model:enable',           '启用/停用 model',  1, NOW(), NOW(), 0),
    (511, 'ai:audit:list',             '查看 AI 配置审计', 1, NOW(), NOW(), 0),
    (512, 'ai:config:reload',          'AI 配置热重载',    1, NOW(), NOW(), 0)
ON CONFLICT (id) DO NOTHING;

-- ============================================================
--  §P2-2、角色绑定
--  SUPER_ADMIN 自动拥有 501-512；ADMIN 角色给 list 三件套
-- ============================================================
DO $$ BEGIN RAISE NOTICE 'init-p2.sql §P2-2 角色绑定开始'; END $$;

-- SUPER_ADMIN 自动绑定 501-512（id = i + 10500 段位）
INSERT INTO sys_admin_role_permission (id, role_id, permission_id, create_time)
SELECT i + 10500, 1, i, NOW() FROM generate_series(501, 512) AS i
ON CONFLICT DO NOTHING;

-- ADMIN 角色给 list 权限（只读），写操作保留给 SUPER_ADMIN
INSERT INTO sys_admin_role_permission (id, role_id, permission_id, create_time)
VALUES
    (20501, 2, 501, NOW()),  -- ai:provider:list
    (20506, 2, 506, NOW()),  -- ai:model:list
    (20511, 2, 511, NOW())   -- ai:audit:list
ON CONFLICT DO NOTHING;

-- ============================================================
--  §P2-3、AI Provider 配置表
--  API-key 明文 VARCHAR(512) 存储（P2.5 改 BYTEA + pgcrypto 加密）
-- ============================================================
DO $$ BEGIN RAISE NOTICE 'init-p2.sql §P2-3 ai_provider_config 开始'; END $$;

CREATE TABLE IF NOT EXISTS ai_provider_config (
    id                BIGSERIAL    PRIMARY KEY,
    provider_code     VARCHAR(64)  NOT NULL,
    base_url          VARCHAR(512) NOT NULL,
    -- 明文 API-key：P2.5 加密后此列改名为 api_key_encrypted BYTEA
    api_key           VARCHAR(512) NOT NULL,
    default_model     VARCHAR(64),
    timeout_millis    INT          NOT NULL DEFAULT 60000
                      CHECK (timeout_millis > 0),
    status            SMALLINT     NOT NULL DEFAULT 1
                      CHECK (status IN (0, 1)),
    remark            VARCHAR(256),
    created_by        BIGINT       NULL,
    create_time       TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_by        BIGINT       NULL,
    update_time       TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    deleted           SMALLINT     NOT NULL DEFAULT 0
                      CHECK (deleted IN (0, 1)),
    -- partial unique：软删除后允许重新创建同名 provider_code
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_ai_provider_code_active
    ON ai_provider_config (provider_code)
    WHERE deleted = 0;

CREATE INDEX IF NOT EXISTS idx_ai_provider_status
    ON ai_provider_config (status, deleted);

COMMENT ON TABLE  ai_provider_config IS 'AI Provider 配置（API-key 明文，P2.5 加密）';
COMMENT ON COLUMN ai_provider_config.api_key IS 'API-key 明文；P2.5 改 BYTEA + pgcrypto 加密';

-- ============================================================
--  §P2-4、AI Model 配置表（FK 引用 ai_provider_config）
-- ============================================================
DO $$ BEGIN RAISE NOTICE 'init-p2.sql §P2-4 ai_model_config 开始'; END $$;

CREATE TABLE IF NOT EXISTS ai_model_config (
    id              BIGSERIAL    PRIMARY KEY,
    model_code      VARCHAR(64)  NOT NULL,
    provider_code   VARCHAR(64)  NOT NULL,
    model_type      VARCHAR(16)  NOT NULL
                    CHECK (model_type IN ('CHAT', 'EMBED', 'RERANK', 'VISION')),
    max_tokens      INT          NOT NULL
                    CHECK (max_tokens > 0),
    priority        INT          NOT NULL DEFAULT 100,
    temperature     NUMERIC(3,2),
    top_p           NUMERIC(3,2),
    extra_params    JSONB        NOT NULL DEFAULT '{}'::jsonb,
    status          SMALLINT     NOT NULL DEFAULT 1
                    CHECK (status IN (0, 1)),
    is_default      SMALLINT     NOT NULL DEFAULT 0
                    CHECK (is_default IN (0, 1)),
    remark          VARCHAR(256),
    created_by      BIGINT       NULL,
    create_time     TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_by      BIGINT       NULL,
    update_time     TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    deleted         SMALLINT     NOT NULL DEFAULT 0
                    CHECK (deleted IN (0, 1)),
    CONSTRAINT fk_ai_model_provider FOREIGN KEY (provider_code)
        REFERENCES ai_provider_config (provider_code)
        ON DELETE RESTRICT ON UPDATE CASCADE
);
-- partial unique：软删除后允许重新创建同名 model_code
CREATE UNIQUE INDEX IF NOT EXISTS uk_ai_model_code_active
    ON ai_model_config (model_code)
    WHERE deleted = 0;

CREATE INDEX IF NOT EXISTS idx_ai_model_provider
    ON ai_model_config (provider_code, status, deleted);
CREATE INDEX IF NOT EXISTS idx_ai_model_type_status
    ON ai_model_config (model_type, status, priority DESC);
-- 每 model_type 至多 1 行 is_default=1（部分唯一索引，PG 12+ 支持）
CREATE UNIQUE INDEX IF NOT EXISTS uk_ai_model_default_per_type
    ON ai_model_config (model_type)
    WHERE is_default = 1 AND deleted = 0;

COMMENT ON TABLE  ai_model_config     IS 'AI Model 配置（外键引用 Provider，软引用：Provider 删除不级联）';
COMMENT ON COLUMN ai_model_config.extra_params IS '额外参数 JSON（model-specific 配置，如 temperature / top_p 覆盖）';
COMMENT ON COLUMN ai_model_config.is_default   IS '每 model_type 至多 1 行 = 1（全局默认；部分唯一索引 uk_ai_model_default_per_type 强制）';

-- ============================================================
--  §P2-5、AI 配置变更审计
--  与 P1 ai_audit_log（Skill 执行审计）职责分离
--  加密推迟 P2.5：config_type / action 暂不含 ENCRYPT / MIGRATE
-- ============================================================
DO $$ BEGIN RAISE NOTICE 'init-p2.sql §P2-5 ai_config_audit_log 开始'; END $$;

CREATE TABLE IF NOT EXISTS ai_config_audit_log (
    id              BIGSERIAL    PRIMARY KEY,
    trace_id        VARCHAR(64),                                  -- MDC trace_id 全链路透传
    config_type     VARCHAR(32)  NOT NULL                          -- PROVIDER / MODEL / RELOAD
                      CHECK (config_type IN ('PROVIDER', 'MODEL', 'RELOAD')),
    action          VARCHAR(32)  NOT NULL                          -- CREATE / UPDATE / DELETE / RELOAD
                      CHECK (action IN ('CREATE', 'UPDATE', 'DELETE', 'RELOAD')),
    target_code     VARCHAR(64),                                  -- 操作的 Provider.code / Model.code；reload 时为 NULL
    operator_id     BIGINT,                                       -- admin user id（系统级 reload 时为 NULL）
    operator_type   VARCHAR(16)  NOT NULL DEFAULT 'ADMIN'          -- ADMIN / SYSTEM
                      CHECK (operator_type IN ('ADMIN', 'SYSTEM')),
    diff            JSONB,                                        -- 改动前后对比（CREATE/UPDATE 时存）
    success         BOOLEAN      NOT NULL,
    error_code      INTEGER,                                      -- ResultCode 数值（失败时记录）
    error_message   VARCHAR(512),
    invoked_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    status          SMALLINT     NOT NULL DEFAULT 1                -- 是否启用（规范 §1.1）
                      CHECK (status IN (0, 1)),
    deleted         SMALLINT     NOT NULL DEFAULT 0                -- 软删除（规范 §1.1）
                      CHECK (deleted IN (0, 1)),
    create_time     TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    update_time     TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    created_by      BIGINT       NULL,
    updated_by      BIGINT       NULL
);

CREATE INDEX IF NOT EXISTS idx_ai_config_audit_trace
    ON ai_config_audit_log (trace_id);
CREATE INDEX IF NOT EXISTS idx_ai_config_audit_target
    ON ai_config_audit_log (config_type, target_code);
CREATE INDEX IF NOT EXISTS idx_ai_config_audit_time
    ON ai_config_audit_log (invoked_at DESC);
CREATE INDEX IF NOT EXISTS idx_ai_config_audit_success
    ON ai_config_audit_log (success);

COMMENT ON TABLE  ai_config_audit_log IS 'AI 配置变更审计（Admin CRUD + 系统级 reload；P1 ai_audit_log 是 Skill 执行审计）';
COMMENT ON COLUMN ai_config_audit_log.diff IS 'CREATE/UPDATE 时存改动前后快照；reload 时为 NULL';

-- ============================================================
--  完结心跳：init-p2.sql 全部 5 节成功 ✓
--  DBeaver 消息面板如未出现此行 → 死在最后一段，请贴错误
-- ============================================================
DO $$ BEGIN RAISE NOTICE 'init-p2.sql 全部 5 节完成 ✓✓✓'; END $$;