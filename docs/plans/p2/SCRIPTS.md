# P2 SQL 脚本执行顺序

> **入口文档** —— 所有 SQL 脚本的标准化执行路径。
> 任何脚本执行异常，先回这里查标准流程。
> **遵循规范**：`docs/DEVELOPMENT-STANDARDS.md §2 SQL 文件规范`

## 4 个脚本的角色

| # | 脚本 | 类别 | 角色 | 何时用 |
|---|---|---|---|---|
| 1 | `src/main/resources/db/init-1-初始化后台管理.sql` | init | **P1 + P2 AI 元数据 DDL 主源**（admin/client/refresh + ai_skill/ai_tool/ai_knowledge/ai_audit + Skill 种子） | 首次部署 + 任何 P1/P2 schema 演进 |
| 2 | `src/main/resources/db/init-2-初始化AI配置.sql` | init | **P2 DDL 主源**（Provider/Model/ConfigAuditLog + 12 AI 权限码 + 角色绑定） | 首次部署 + 任何 P2 schema 演进 |
| 3 | `src/main/resources/db/seed-1-默认AI业务数据.sql` | seed | **P2 种子数据**（1 Provider + 3 Model INSERT + 6 项验证 metric） | 首次部署 + 新增 Provider/Model 时 |
| 4 | `src/main/resources/db/migrate-1-统一软删除规范.sql` | migrate | **架构迁移**（4 张 P2 AI 表从初版 DDL 升级到符合 DEVELOPMENT-STANDARDS 4 字段规范） | 已部署 DB 的存量升级 |

> **目录约定**（2026-07-25 起）：
> - 所有成品 SQL 统一在 `src/main/resources/db/`
> - 设计文档（*.md）保留在 `docs/plans/p2/`
> - 命名格式：`<init|seed|migrate>-<顺序>-<业务名>.sql`
> - **没有 cleanup-* 脚本** —— 重置场景靠 `DROP TABLE` + 重跑 init-*（`ON CONFLICT` 兜底）

## 默认场景

**所有 `init-*` 脚本假设目标 DB 是空的**（首次部署）：
- `init-1-初始化后台管理.sql`：在空 DB 上跑通，建 sys_admin_*/sys_client_*/AI 框架元数据/Audit/Skill 种子
- `init-2-初始化AI配置.sql`：依赖 init-1 已建（要 sys_admin_* 表存在），自身在空 DB 上能跑通
- `seed-1-默认AI业务数据.sql`：依赖 init-2 已建（要 ai_provider_config/ai_model_config 表存在）

**`migrate-1-统一软删除规范.sql` 适用于已有 DB 的存量升级**：
- 把 P2 初版 DDL 升级到符合 DEVELOPMENT-STANDARDS 4 字段规范
- 空 DB 上跑过/没跑过 init-* 都安全（`ADD COLUMN IF NOT EXISTS` + `IF EXISTS` 守卫）
- 反复执行安全（`DROP IF EXISTS` + `ADD CONSTRAINT` 幂等）
- 详见 ADR 0010-soft-delete-standard.md

## 执行顺序

### 场景 A：首次部署（全新 DB）

```
psql:
  $ psql -U postgres -d novel_generator -v ON_ERROR_STOP=1 -f src/main/resources/db/init-1-初始化后台管理.sql
  $ psql -U postgres -d novel_generator -v ON_ERROR_STOP=1 -f src/main/resources/db/init-2-初始化AI配置.sql
  $ psql -U postgres -d novel_generator -v ON_ERROR_STOP=1 -f src/main/resources/db/seed-1-默认AI业务数据.sql

DBeaver:
  1. 文件 → 打开 → init-1-初始化后台管理.sql → Ctrl+A → Ctrl+Enter
  2. 文件 → 打开 → init-2-初始化AI配置.sql → Ctrl+A → Ctrl+Enter（消息面板看 5 行 NOTICE）
  3. 编辑器打开 seed-1-默认AI业务数据.sql → Ctrl+H 替换 <YOUR_REAL_API_KEY> → Ctrl+A → Ctrl+Enter
  4. 看最后 6 项 metric：
        providers_enabled = 1
        models_enabled = 3
        default_chat_models = 1
        default_embed_models = 1
```

### 场景 B：完全重置 P2（保留 P1）

不需要 cleanup 脚本。两步搞定：

```sql
-- 1. DROP P2 表（init-2 的 DDL 会重建）
DROP TABLE IF EXISTS ai_model_config       CASCADE;
DROP TABLE IF EXISTS ai_config_audit_log   CASCADE;

-- 2. 重跑 init-2 + seed-1（IF NOT EXISTS + ON CONFLICT 幂等）
```

### 场景 C：单独补建 P2 资源（偶发丢表）

```
仅跑 init-2-初始化AI配置.sql（IF NOT EXISTS / ON CONFLICT 幂等）
```

### 场景 D：已有 DB 升级到 4 字段规范

适用于已部署 init-1/init-2 但 P2 AI 表仍是初版 DDL（`created_at`/`status VARCHAR`）的存量库：

```
psql:
  $ psql -U postgres -d novel_generator -v ON_ERROR_STOP=1 -f src/main/resources/db/migrate-1-统一软删除规范.sql

DBeaver:
  1. 文件 → 打开 → migrate-1-统一软删除规范.sql → Ctrl+A → Ctrl+Enter（消息面板看 7 行 NOTICE）
  2. 末尾 4 段验证 SELECT 都应返回正确结果
```

## 关键约束

- 所有 init-* 单文件 < 200 行 DDL/DML（init-1 是 P1+P2 元数据混合体，580 行 —— 后续会按业务拆分为 init-1~init-N）
- 所有 DDL 用 `IF NOT EXISTS`，所有 INSERT 用 `ON CONFLICT (...) DO NOTHING`
- 每个 init-* 按业务分章节 `§X`，每章节起止心跳 `DO $$ BEGIN RAISE NOTICE '...'; END $$;`
- 末尾 1~2 段验证 SELECT（用 `information_schema` 或 `COUNT(*)`）
- P1 历史表（sys_admin_*/sys_client_*）沿用 `created_at`/`updated_at` 命名，P2 新表用 `create_time`/`update_time`
- 时间字段统一 `TIMESTAMPTZ`，禁止 TIMESTAMP
- `status` 统一 `SMALLINT(0,1)`，禁止 VARCHAR
- 软删除统一 `deleted SMALLINT(0,1)`，业务查询加 `WHERE deleted = 0`

## 历史问题与修复记录

| 日期 | 问题 | 修复 |
|---|---|---|
| 2026-07-25 | psql 默认吞错导致 §六 失败 → §九 静默丢表 | init-1 顶部加 `-v ON_ERROR_STOP=1` 提示 |
| 2026-07-25 | `\set ON_ERROR_STOP on` 在 DBeaver 报语法错 | 移除元命令，改为注释指引 |
| 2026-07-25 | 软删除列命名不统一（部分 AI 表用 status 兼任，ai_skill_definition 还有 DRAFT 状态） | 新增 ADR 0010 全库统一 `deleted SMALLINT` 规范；4 张 AI 表 DDL 更新；migrate-1 升级到 7 节 |
| 2026-07-25 | P2 新表未按 `DEVELOPMENT-STANDARDS.md §1` 4 字段规范设计（`created_at`/`status VARCHAR`/`enabled` 冗余/TIMESTAMP/无 update_time 触发器） | 4 张 AI 表 DDL 按规范重写；migrate-1 加 §3-6 完整迁移（字段名/类型/触发器/冗余字段清理）；seed-1 重命名（原 init-3）|