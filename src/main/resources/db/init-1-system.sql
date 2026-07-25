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
--  ★★★ 默认场景：空数据库（首次部署） ★★★
--  本脚本假设目标 DB 是空的；CREATE 用 IF NOT EXISTS，INSERT 用 ON CONFLICT 幂等


-- ============================================================
--  零、update_time 自动刷新触发器（公共函数 + 批量安装）
-- ============================================================
--  公共触发器函数：UPDATE 时自动把 update_time 写为 NOW()
--  覆盖 MyBatis-Plus MetaObjectHandler 不能覆盖的原生 SQL 路径
CREATE OR REPLACE FUNCTION trg_set_update_time()
RETURNS TRIGGER AS $$
BEGIN
    NEW.update_time = NOW();
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

-- ★ 触发器块已迁移到 §九 末尾（在所有表建好之后再装，避免表不存在导致失败）
DO $$ BEGIN RAISE NOTICE 'init-1 §零 trigger block deferred to §九'; END $$;
--  非空 DB 重置场景请先跑 cleanup-1-清理P2资源.sql（同目录）
--
--  一次性执行：psql -U postgres -d novel_generator -v ON_ERROR_STOP=1 -f init.sql
--  重复执行安全：所有 DDL/DML 都用 IF NOT EXISTS / ON CONFLICT 幂等
--  ★★★ 必须带 -v ON_ERROR_STOP=1 ★★★
--     psql 默认吞错继续跑，但 PG 12+ 的 DDL 在事务里，后续 CREATE 静默失败
--     P2 上线踩坑：§六 失败导致 §九 静默丢表（2026-07-25）
--
--  ⚠️  当前 init-1-初始化后台管理.sql 仅含 P1 + P2 AI 元数据范围（§一~§八）
--  P2 部分（Provider / Model / 审计表 / AI 权限码 / 角色绑定）已拆出到 init-2-初始化AI配置.sql（同目录）
--  P2 业务数据填入：seed-1-默认AI业务数据.sql（同目录）
--  （已删除 cleanup-* 脚本——重置靠 DROP TABLE + 重跑 init-*）
--
--  ★★★ 4 个脚本的执行顺序详见 ../docs/plans/p2/SCRIPTS.md ★★★
--
--  更新记录：
--    2026-07-25 §九 §十 拆出到 init-2-初始化AI配置.sql（按功能模块拆分，DBeaver 友好）
--                所有成品 SQL 统一到 src/main/resources/db/
--                init-3 改名 seed-1（按规范种子数据用 seed-* 前缀）
--                加 ON_ERROR_STOP 提示；移除 \set 元命令
--                ★ 真的修正 admin 密码：123456 → BCrypt $2b$10$...（Hutool 兼容）
--                4 张 P2 AI 表按 DEVELOPMENT-STANDARDS 4 字段规范重写
--    2026-07-20 admin 与 client 表完全物理隔离
--                sys_refresh_token 加 user_type 字段
-- ============================================================

-- ============================================================
DO $$ BEGIN RAISE NOTICE 'init.sql §一 Admin 端（管理员）开始'; END $$;
--  一、Admin 端（管理员）
-- ============================================================

-- 1. admin 端用户表
CREATE TABLE IF NOT EXISTS sys_admin_user (
    id                BIGSERIAL PRIMARY KEY,
    username          VARCHAR(50)  NOT NULL,
    password          VARCHAR(100) NOT NULL,           -- BCrypt hash
    nickname          VARCHAR(50),
    email             VARCHAR(100),
    phone             VARCHAR(20),
    avatar            VARCHAR(255),
    status            SMALLINT     NOT NULL DEFAULT 1, -- 1=启用 0=禁用
    last_login_time   TIMESTAMPTZ,
    last_login_ip     VARCHAR(50),
    created_by        BIGINT,
    create_time       TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_by        BIGINT,
    update_time       TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    deleted           SMALLINT     NOT NULL DEFAULT 0
);
-- partial unique：软删除后允许重新创建同名 username
CREATE UNIQUE INDEX IF NOT EXISTS uk_sys_admin_user_username_active
    ON sys_admin_user (username)
    WHERE deleted = 0;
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
    created_by   BIGINT,
    create_time  TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_by   BIGINT,
    update_time  TIMESTAMPTZ,
    deleted      SMALLINT     NOT NULL DEFAULT 0
);
-- partial unique：软删除后允许重新创建同名 code
CREATE UNIQUE INDEX IF NOT EXISTS uk_sys_admin_role_code_active
    ON sys_admin_role (code)
    WHERE deleted = 0;
COMMENT ON TABLE sys_admin_role IS '管理员角色表';

-- 3. admin 端用户-角色关联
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
-- partial unique：业务"取消关联"走软删除（deleted=1），重新分配同一对 (user_id, role_id) 时
-- 需要允许 (deleted=1) 的历史行与新 (deleted=0) 行共存
CREATE UNIQUE INDEX IF NOT EXISTS uk_sys_admin_user_role_active
    ON sys_admin_user_role (user_id, role_id)
    WHERE deleted = 0;
CREATE INDEX IF NOT EXISTS idx_sys_admin_user_role_user ON sys_admin_user_role(user_id);
CREATE INDEX IF NOT EXISTS idx_sys_admin_user_role_role ON sys_admin_user_role(role_id);

-- 4. admin 端权限点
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
-- partial unique：软删除后允许重新创建同名 code
CREATE UNIQUE INDEX IF NOT EXISTS uk_sys_admin_permission_code_active
    ON sys_admin_permission (code)
    WHERE deleted = 0;

-- 5. admin 端角色-权限关联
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
    ON sys_admin_role_permission (role_id, permission_id)
    WHERE deleted = 0;
CREATE INDEX IF NOT EXISTS idx_sys_admin_role_permission_role ON sys_admin_role_permission(role_id);

-- ============================================================
DO $$ BEGIN RAISE NOTICE 'init.sql §二 Client 端（用户端）开始'; END $$;
--  二、Client 端（用户端）
-- ============================================================

-- 6. client 端用户表
CREATE TABLE IF NOT EXISTS sys_client_user (
    id                BIGSERIAL PRIMARY KEY,
    username          VARCHAR(50)  NOT NULL,
    password          VARCHAR(100) NOT NULL,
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
-- partial unique：软删除后允许重新创建同名 username
CREATE UNIQUE INDEX IF NOT EXISTS uk_sys_client_user_username_active
    ON sys_client_user (username)
    WHERE deleted = 0;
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
    created_by   BIGINT,
    create_time  TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_by   BIGINT,
    update_time  TIMESTAMPTZ,
    deleted      SMALLINT     NOT NULL DEFAULT 0
);
-- partial unique：软删除后允许重新创建同名 code
CREATE UNIQUE INDEX IF NOT EXISTS uk_sys_client_role_code_active
    ON sys_client_role (code)
    WHERE deleted = 0;
COMMENT ON TABLE sys_client_role IS '客户端角色表';

-- 8. client 端用户-角色关联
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
    ON sys_client_user_role (user_id, role_id)
    WHERE deleted = 0;
CREATE INDEX IF NOT EXISTS idx_sys_client_user_role_user ON sys_client_user_role(user_id);
CREATE INDEX IF NOT EXISTS idx_sys_client_user_role_role ON sys_client_user_role(role_id);

-- 9. client 端权限点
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
-- partial unique：软删除后允许重新创建同名 code
CREATE UNIQUE INDEX IF NOT EXISTS uk_sys_client_permission_code_active
    ON sys_client_permission (code)
    WHERE deleted = 0;

-- 10. client 端角色-权限关联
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
    ON sys_client_role_permission (role_id, permission_id)
    WHERE deleted = 0;
CREATE INDEX IF NOT EXISTS idx_sys_client_role_permission_role ON sys_client_role_permission(role_id);

-- ============================================================
DO $$ BEGIN RAISE NOTICE 'init.sql §三 Refresh Token（共享）开始'; END $$;
--  三、共享：Refresh Token（admin 和 client 共用，用 user_type 区分）
-- ============================================================

CREATE TABLE IF NOT EXISTS sys_refresh_token (
    id          BIGSERIAL PRIMARY KEY,
    user_id     BIGINT       NOT NULL,
    user_type   VARCHAR(20)  NOT NULL,               -- ADMIN 或 CLIENT
    token       VARCHAR(100) NOT NULL,
    device      VARCHAR(100),
    ip          VARCHAR(50),
    expires_at  TIMESTAMPTZ  NOT NULL,
    revoked     SMALLINT     NOT NULL DEFAULT 0,     -- 业务字段：撤销 token（登出/封禁）
    status      SMALLINT     NOT NULL DEFAULT 1,     -- 审计字段：与 revoked 互不冲突
    created_by  BIGINT,
    create_time TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_by  BIGINT,
    update_time TIMESTAMPTZ,
    deleted     SMALLINT     NOT NULL DEFAULT 0      -- 审计字段：误删恢复（refresh_token 过期清理仍用物理 DELETE）
);
-- partial unique：软删除后允许重新签发同名 token（极端情况：碰撞 + 已删旧记录）
CREATE UNIQUE INDEX IF NOT EXISTS uk_sys_refresh_token_active
    ON sys_refresh_token (token)
    WHERE deleted = 0;
CREATE INDEX IF NOT EXISTS idx_sys_refresh_user    ON sys_refresh_token(user_id);
CREATE INDEX IF NOT EXISTS idx_sys_refresh_user_type ON sys_refresh_token(user_type);
CREATE INDEX IF NOT EXISTS idx_sys_refresh_expires ON sys_refresh_token(expires_at);

-- ============================================================
DO $$ BEGIN RAISE NOTICE 'init.sql §四 初始化数据开始'; END $$;
--  四、初始化数据
-- ============================================================

-- ============== Admin 端：角色 ==============
INSERT INTO sys_admin_role (id, code, name, description, sort, status, create_time, update_time, deleted)
VALUES
    (1, 'SUPER_ADMIN', '超级管理员', '拥有所有权限',           1, 1, NOW(), NOW(), 0),
    (2, 'ADMIN',       '管理员',     '管理端日常操作权限',     2, 1, NOW(), NOW(), 0),
    (3, 'AUDITOR',     '审核员',     '只能审核内容',           3, 1, NOW(), NOW(), 0)
ON CONFLICT (id) DO NOTHING;

-- ============== Admin 端：权限点 ==============
INSERT INTO sys_admin_permission (id, code, name, status, create_time, update_time, deleted)
VALUES
    -- 用户管理
    (101, 'admin:user:list',           '查看用户',         1, NOW(), NOW(), 0),
    (102, 'admin:user:create',         '创建用户',         1, NOW(), NOW(), 0),
    (103, 'admin:user:update',         '编辑用户',         1, NOW(), NOW(), 0),
    (104, 'admin:user:delete',         '删除用户',         1, NOW(), NOW(), 0),
    (105, 'admin:user:reset-password', '重置用户密码',     1, NOW(), NOW(), 0),
    (106, 'admin:user:assign-role',    '分配用户角色',     1, NOW(), NOW(), 0),
    -- 角色管理
    (201, 'admin:role:list',           '查看角色',         1, NOW(), NOW(), 0),
    (202, 'admin:role:create',         '创建角色',         1, NOW(), NOW(), 0),
    (203, 'admin:role:update',         '编辑角色',         1, NOW(), NOW(), 0),
    (204, 'admin:role:delete',         '删除角色',         1, NOW(), NOW(), 0),
    (205, 'admin:role:assign-permission', '分配角色权限', 1, NOW(), NOW(), 0),
    -- 内容审核（预留）
    (301, 'admin:novel:list',          '查看所有小说',     1, NOW(), NOW(), 0),
    (302, 'admin:novel:review',        '审核内容',         1, NOW(), NOW(), 0),
    -- 仪表盘
    (401, 'admin:dashboard',           '数据看板',         1, NOW(), NOW(), 0)
    -- P2 AI 权限码（501-512）已拆出到 docs/plans/p2/init-p2.sql
ON CONFLICT (id) DO NOTHING;

-- ============== Admin 端：角色-权限绑定 ==============
-- SUPER_ADMIN 拥有所有 admin 权限
INSERT INTO sys_admin_role_permission (id, role_id, permission_id, create_time)
SELECT i + 10000, 1, i, NOW() FROM generate_series(101, 106) AS i
ON CONFLICT DO NOTHING;
INSERT INTO sys_admin_role_permission (id, role_id, permission_id, create_time)
SELECT i + 10100, 1, i, NOW() FROM generate_series(201, 205) AS i
ON CONFLICT DO NOTHING;
INSERT INTO sys_admin_role_permission (id, role_id, permission_id, create_time)
SELECT i + 10200, 1, i, NOW() FROM generate_series(301, 302) AS i
ON CONFLICT DO NOTHING;
INSERT INTO sys_admin_role_permission (id, role_id, permission_id, create_time)
VALUES (10401, 1, 401, NOW())
ON CONFLICT DO NOTHING;
-- P2 SUPER_ADMIN 绑定 501-512 已拆出到 docs/plans/p2/init-p2.sql

-- ADMIN：除删除用户外的大部分权限
INSERT INTO sys_admin_role_permission (id, role_id, permission_id, create_time)
VALUES
    (20001, 2, 101, NOW()),
    (20002, 2, 102, NOW()),
    (20003, 2, 103, NOW()),
    (20005, 2, 105, NOW()),
    (20006, 2, 106, NOW()),
    (20007, 2, 201, NOW()),
    (20011, 2, 301, NOW()),
    (20012, 2, 302, NOW()),
    (20013, 2, 401, NOW())
    -- P2 ADMIN 角色绑定 list 三件套（20501/20506/20511）已拆出到 init-p2.sql
ON CONFLICT DO NOTHING;

-- AUDITOR：只能审核
INSERT INTO sys_admin_role_permission (id, role_id, permission_id, create_time)
VALUES
    (30001, 3, 301, NOW()),
    (30002, 3, 302, NOW()),
    (30003, 3, 401, NOW())
ON CONFLICT DO NOTHING;

-- ============== Admin 端：示例账号 ==============
-- 所有账号默认密码：123456（BCrypt 哈希，强度 10）
INSERT INTO sys_admin_user (id, username, password, nickname, email, status, last_login_time, create_time, update_time, deleted)
VALUES
    (1, 'admin',   '$2b$10$HakK99RtyWbWGwB1TdCIv.tGaJnZHkNBdwGFiZ3aGFiA9DJ.7vdAa', '超级管理员', 'admin@example.com',   1, NOW(), NOW(), NOW(), 0),
    (2, 'auditor', '$2b$10$gnMu7qiXka.PBLOeNPvNH.H9ARqa8LW4YZ8jvdPLI46qCtboZbywu', '审核员',     'auditor@example.com', 1, NULL,  NOW(), NOW(), 0)
ON CONFLICT (id) DO NOTHING;

INSERT INTO sys_admin_user_role (id, user_id, role_id, create_time)
VALUES
    (1, 1, 1, NOW()),  -- admin -> SUPER_ADMIN
    (2, 2, 3, NOW())   -- auditor -> AUDITOR
ON CONFLICT DO NOTHING;

-- ============== Client 端：角色 ==============
INSERT INTO sys_client_role (id, code, name, description, sort, status, create_time, update_time, deleted)
VALUES
    (1, 'USER', '普通用户', '普通用户权限',     1, 1, NOW(), NOW(), 0),
    (2, 'VIP',  'VIP 用户', 'VIP 特权',        2, 1, NOW(), NOW(), 0)
ON CONFLICT (id) DO NOTHING;

-- ============== Client 端：权限点 ==============
INSERT INTO sys_client_permission (id, code, name, status, create_time, update_time, deleted)
VALUES
    (101, 'client:novel:list',     '查看自己的小说',     1, NOW(), NOW(), 0),
    (102, 'client:novel:create',   '创建小说',           1, NOW(), NOW(), 0),
    (103, 'client:novel:update',   '编辑小说',           1, NOW(), NOW(), 0),
    (104, 'client:novel:delete',   '删除小说',           1, NOW(), NOW(), 0),
    (105, 'client:chapter:list',   '查看自己的章节',     1, NOW(), NOW(), 0),
    (106, 'client:chapter:create', '创建章节',           1, NOW(), NOW(), 0),
    (201, 'vip:priority',          'VIP 优先生成',       1, NOW(), NOW(), 0),
    (202, 'vip:no_daily_limit',    'VIP 无日次数限制',   1, NOW(), NOW(), 0),
    (203, 'vip:advanced_model',    'VIP 高级模型',       1, NOW(), NOW(), 0)
ON CONFLICT (id) DO NOTHING;

-- ============== Client 端：角色-权限绑定 ==============
-- USER 角色：客户端基础
INSERT INTO sys_client_role_permission (id, role_id, permission_id, create_time)
SELECT i + 1000, 1, i, NOW() FROM generate_series(101, 106) AS i
ON CONFLICT DO NOTHING;

-- VIP 角色：USER 全部 + VIP 特权
INSERT INTO sys_client_role_permission (id, role_id, permission_id, create_time)
SELECT i + 2000, 2, i, NOW() FROM generate_series(101, 106) AS i
ON CONFLICT DO NOTHING;
INSERT INTO sys_client_role_permission (id, role_id, permission_id, create_time)
VALUES
    (3001, 2, 201, NOW()),
    (3002, 2, 202, NOW()),
    (3003, 2, 203, NOW())
ON CONFLICT DO NOTHING;

-- ============== Client 端：示例账号 ==============
INSERT INTO sys_client_user (id, username, password, nickname, email, status, last_login_time, create_time, update_time, deleted)
VALUES
    (1, 'user', '123456', '测试用户', 'user@example.com', 1, NULL, NOW(), NOW(), 0),
    (2, 'vip',  '123456', 'VIP 用户', 'vip@example.com',  1, NULL, NOW(), NOW(), 0)
ON CONFLICT (id) DO NOTHING;

INSERT INTO sys_client_user_role (id, user_id, role_id, create_time)
VALUES
    (1, 1, 1, NOW()),  -- user -> USER
    (2, 2, 2, NOW())   -- vip  -> VIP
ON CONFLICT DO NOTHING;

-- ============================================================
DO $$ BEGIN RAISE NOTICE 'init.sql §五 收尾校验开始'; END $$;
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
DO $$ BEGIN RAISE NOTICE 'init.sql §六 AI 框架元数据表开始（需 pgvector）'; END $$;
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
-- partial unique：软删除后允许重新创建同名 skill code
CREATE UNIQUE INDEX IF NOT EXISTS uk_ai_skill_definition_code_active
    ON ai_skill_definition (code)
    WHERE deleted = 0;

CREATE INDEX IF NOT EXISTS idx_ai_skill_status_code ON ai_skill_definition(status, code);

COMMENT ON TABLE  ai_skill_definition IS 'AI Skill JSONB 驱动定义表 - 见 docs/plans/2026-07-22-ai-framework-design.md Part 2';
COMMENT ON COLUMN ai_skill_definition.rag_config       IS '嵌入结构见 Part 2.1.3：collection / topK / threshold / filter / auto_format_chunk / max_chunk_chars';
COMMENT ON COLUMN ai_skill_definition.allow_tool_codes IS 'varchar[] 范式，例如：["novel.outline.write","knowledge.retrieve"]';

-- 4) AI Tool 元数据表（启动期反射同步，DB 是镜像）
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
-- partial unique：软删除后允许重新创建同名 tool code
CREATE UNIQUE INDEX IF NOT EXISTS uk_ai_tool_definition_code_active
    ON ai_tool_definition (code)
    WHERE deleted = 0;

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
    status       SMALLINT     NOT NULL DEFAULT 1
                 CHECK (status IN (0, 1)),
    create_time  TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    update_time  TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    created_by   BIGINT       NULL,
    updated_by   BIGINT       NULL,
    deleted      SMALLINT     NOT NULL DEFAULT 0
                 CHECK (deleted IN (0, 1))

    -- partial unique：软删除后允许重新插入同一 (collection, doc_id, chunk_index) 三元组
);
CREATE UNIQUE INDEX IF NOT EXISTS ai_kc_unique_active
    ON ai_knowledge_chunk (collection, doc_id, chunk_index)
    WHERE deleted = 0;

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
DO $$ BEGIN RAISE NOTICE 'init.sql §七 AI 审计日志表开始'; END $$;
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
DO $$ BEGIN RAISE NOTICE 'init.sql §八 AI Skill 种子数据开始'; END $$;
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
    create_time, update_time, created_by, updated_by
) VALUES
('novel.outline', '大纲生成', '生成玄幻短剧大纲',
 'You are a fantasy short-drama outline expert. Genre: ${genre}. Target chapters: ${chapters}.',
 false, '[]'::jsonb, '[]'::jsonb,
 '[]'::jsonb, '[]'::jsonb,
 3, 1, 1,
 NOW(), NOW(), 1, 1),

('novel.chapter', '章节生成', '根据大纲生成单章',
 'You are a fantasy short-drama chapter writer. Outline: ${outline}. Chapter index: ${index}.',
 false, '[]'::jsonb, '[]'::jsonb,
 '[]'::jsonb, '[]'::jsonb,
 3, 1, 1,
 NOW(), NOW(), 1, 1),

('novel.polish', '文本润色', '润色短剧对白',
 'You are a short-drama dialogue polisher. Tone: ${tone}. Text: ${text}.',
 false, '[]'::jsonb, '[]'::jsonb,
 '[]'::jsonb, '[]'::jsonb,
 1, 1, 1,                                            -- max_tool_loop 0→1（满足 CHECK 1-20）
 NOW(), NOW(), 1, 1)

ON CONFLICT (code) WHERE deleted = 0 DO NOTHING;


-- ============================================================
--  九、COMMENT ON 补齐（PR-2 落地）
--  范围：init-1 中 7 张 sys_* 表（建表时遗漏 COMMENT）
-- ============================================================

-- 1) sys_admin_permission
COMMENT ON TABLE  sys_admin_permission             IS '后台权限码表 - 静态定义，由 AdminRoleManageService 启动加载';
COMMENT ON COLUMN sys_admin_permission.code        IS '权限编码，例：admin.user.create / admin.role.assign';
COMMENT ON COLUMN sys_admin_permission.name        IS '权限名（中文展示用）';
COMMENT ON COLUMN sys_admin_permission.status      IS '0=禁用 1=启用';
COMMENT ON COLUMN sys_admin_permission.deleted     IS '0=正常 1=软删除';

-- 2) sys_admin_user_role（中间表）
COMMENT ON TABLE  sys_admin_user_role              IS '后台用户-角色关联（多对多）；业务取消关联走软删除（partial unique 允许重新分配）';
COMMENT ON COLUMN sys_admin_user_role.user_id      IS 'sys_admin_user.id';
COMMENT ON COLUMN sys_admin_user_role.role_id      IS 'sys_admin_role.id';
COMMENT ON COLUMN sys_admin_user_role.deleted      IS '0=有效关联 1=已取消关联';

-- 3) sys_admin_role_permission（中间表）
COMMENT ON TABLE  sys_admin_role_permission        IS '后台角色-权限关联（多对多）；业务取消授权走软删除';
COMMENT ON COLUMN sys_admin_role_permission.role_id        IS 'sys_admin_role.id';
COMMENT ON COLUMN sys_admin_role_permission.permission_id  IS 'sys_admin_permission.id';
COMMENT ON COLUMN sys_admin_role_permission.deleted        IS '0=有效授权 1=已取消';

-- 4) sys_client_permission
COMMENT ON TABLE  sys_client_permission             IS '客户端权限码表';
COMMENT ON COLUMN sys_client_permission.code        IS '权限编码，例：novel.read / chapter.read';
COMMENT ON COLUMN sys_client_permission.name        IS '权限名（中文展示用）';
COMMENT ON COLUMN sys_client_permission.status      IS '0=禁用 1=启用';
COMMENT ON COLUMN sys_client_permission.deleted     IS '0=正常 1=软删除';

-- 5) sys_client_user_role（中间表）
COMMENT ON TABLE  sys_client_user_role              IS '客户端用户-角色关联（多对多）；业务取消关联走软删除';
COMMENT ON COLUMN sys_client_user_role.user_id      IS 'sys_client_user.id';
COMMENT ON COLUMN sys_client_user_role.role_id      IS 'sys_client_role.id';
COMMENT ON COLUMN sys_client_user_role.deleted      IS '0=有效关联 1=已取消关联';

-- 6) sys_client_role_permission（中间表）
COMMENT ON TABLE  sys_client_role_permission        IS '客户端角色-权限关联（多对多）；业务取消授权走软删除';
COMMENT ON COLUMN sys_client_role_permission.role_id        IS 'sys_client_role.id';
COMMENT ON COLUMN sys_client_role_permission.permission_id  IS 'sys_client_permission.id';
COMMENT ON COLUMN sys_client_role_permission.deleted        IS '0=有效授权 1=已取消';

-- 7) sys_refresh_token
COMMENT ON TABLE  sys_refresh_token             IS 'Refresh Token 表（admin + client 共用；用 user_type 区分；物理清理过期 token）';
COMMENT ON COLUMN sys_refresh_token.user_type   IS 'ADMIN 或 CLIENT';
COMMENT ON COLUMN sys_refresh_token.user_id     IS '对应用户 ID';
COMMENT ON COLUMN sys_refresh_token.token       IS 'Refresh Token 字符串（partial unique 允许重新签发同名 token）';
COMMENT ON COLUMN sys_refresh_token.expires_at  IS '过期时间';
COMMENT ON COLUMN sys_refresh_token.revoked     IS '0=有效 1=已撤销（业务撤销，与 deleted 职责分离）';
COMMENT ON COLUMN sys_refresh_token.deleted      IS '0=正常 1=软删除（审计字段）';


-- P2-now 起 §九 §十 整段已拆出到 init-2-初始化AI配置.sql（同目录）

-- ============================================================
--  §九、update_time 触发器集中安装（从原 §零 L29-L58 移来；此刻所有 15 张表已建好）
-- ============================================================
DO $$
DECLARE
    t TEXT;
BEGIN
    FOREACH t IN ARRAY ARRAY[
        'sys_admin_user',
        'sys_admin_role',
        'sys_admin_user_role',
        'sys_admin_permission',
        'sys_admin_role_permission',
        'sys_client_user',
        'sys_client_role',
        'sys_client_user_role',
        'sys_client_permission',
        'sys_client_role_permission',
        'sys_refresh_token',
        'ai_skill_definition',
        'ai_tool_definition',
        'ai_knowledge_chunk',
        'ai_audit_log'
    ] LOOP
        EXECUTE format('DROP TRIGGER IF EXISTS set_update_time ON %I', t);
        EXECUTE format(
            'CREATE TRIGGER set_update_time BEFORE UPDATE ON %I '
            'FOR EACH ROW EXECUTE FUNCTION trg_set_update_time()',
            t
        );
    END LOOP;
END $$;

DO $$ BEGIN RAISE NOTICE 'init-1 §九 触发器集中安装完成 ✓ (15 张表)'; END $$;

