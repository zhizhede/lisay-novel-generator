# ADR 0010: 数据库 4 字段通用规范（软删除 + 启用状态 + 时间）

**状态**：已接受 (2026-07-25)
**决策者**：用户
**关联规范**：`docs/DEVELOPMENT-STANDARDS.md §1 数据库表规范`

## 背景

项目早期部分 AI 表（ai_skill_definition / ai_tool_definition / ai_audit_log / ai_config_audit_log）有以下设计偏差：

1. 用 `status` 字段兼任软删除（语义混淆）
2. `status` 用 VARCHAR 存 'ACTIVE'/'DISABLED'，与 SMALLINT 0/1 不一致
3. 时间字段用 `created_at`/`updated_at`，与新规范 `create_time`/`update_time` 不一致
4. `ai_tool_definition.enabled` 与 status 字段重复
5. `ai_audit_log.invoked_at` 用 TIMESTAMP（无时区），违反"时间统一 TIMESTAMPTZ"
6. `update_time` 无自动刷新机制，需业务代码手动维护

## 决策

**所有 P2 新表必须包含 4 个标准字段**（业务表通用）：

| 字段 | 语义 | 类型 | 默认 | 约束 |
|---|---|---|---|---|
| `create_time` | 创建时间 | `TIMESTAMPTZ` | `NOW()` | `NOT NULL` |
| `update_time` | 更新时间 | `TIMESTAMPTZ` | `NOW()` | `NOT NULL`，触发器自动刷新 |
| `deleted` | 软删除 | `SMALLINT` | `0` | `NOT NULL CHECK (deleted IN (0,1))` |
| `status` | 是否启用 | `SMALLINT` | `1` | `NOT NULL CHECK (status IN (0,1))` |

**核心约束**：

- **字段命名**：用 `create_time` / `update_time`（不用 created_at / updated_at）
- **status 语义**：是否启用（0=禁用，1=启用）；不再承担软删除职责
- **软删除**：用 `deleted SMALLINT` 独立于 status
- **update_time 触发器**：`BEFORE UPDATE` 自动刷新，业务代码不必维护
- **时间类型**：所有时间字段统一 `TIMESTAMPTZ`，禁止 TIMESTAMP
- **业务字段命名**：表内业务时间字段（如 audit log 的 `invoked_at`）保留，但额外加 4 字段
- **冗余字段禁止**：如 `enabled` 与 `status` 语义重复，合并到 status

**适用范围**：全数据库，P2 及之后所有新表 + 演进变更必须按此规范。

## 影响范围

| 表 | 之前 | 之后 |
|---|---|---|
| `ai_skill_definition` | `created_at`/`updated_at` + `status VARCHAR` + 含 `DRAFT` 状态 | `create_time`/`update_time` + `status SMALLINT` + 触发器 + 4 字段 |
| `ai_tool_definition` | `created_at`/`updated_at` + `enabled BOOLEAN` + `status VARCHAR` | `create_time`/`update_time` + 删 `enabled` + `status SMALLINT` + 触发器 + 4 字段 |
| `ai_audit_log` | `invoked_at TIMESTAMP` + 无 4 字段 | `invoked_at TIMESTAMPTZ` + `create_time`/`update_time` + `status SMALLINT` + `deleted` + 触发器 |
| `ai_config_audit_log` | `invoked_at TIMESTAMPTZ` + 无 4 字段 | + `create_time`/`update_time` + `status SMALLINT` + `deleted` + 触发器 |
| `sys_admin_*` / `sys_client_*` | `created_at`/`updated_at` + `deleted` | 不变（P1 历史兼容） |
| `ai_provider_config` / `ai_model_config` | 已 `deleted` | 不变（沿用旧字段名） |
| `ai_knowledge_chunk` | 已 `deleted BOOLEAN` | 不变 |

## 迁移策略

执行 `migrate-1-统一软删除规范.sql`：

1. 加 `deleted` 列（4 张 AI 表）
2. 加 `status SMALLINT` 列（4 张 AI 表）
3. `RENAME COLUMN created_at → create_time, updated_at → update_time`
4. 改 `invoked_at` 类型为 `TIMESTAMPTZ`（ai_audit_log）
5. 迁移 `status VARCHAR` 值：'ACTIVE' → 1，'DISABLED' → 0，'DRAFT' → 0
6. 改 `status` 类型为 `SMALLINT`
7. 加 `update_time` 触发器（共用 `trg_set_update_time()` 函数）
8. 删除 `ai_tool_definition.enabled` 冗余字段

幂等执行安全（IF NOT EXISTS / IF EXISTS 守卫）。

## 触发器设计

```sql
CREATE OR REPLACE FUNCTION trg_set_update_time()
RETURNS TRIGGER AS $$
BEGIN
    NEW.update_time = NOW();
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

-- 每张表加触发器
CREATE TRIGGER set_update_time BEFORE UPDATE ON <table>
    FOR EACH ROW EXECUTE FUNCTION trg_set_update_time();
```

业务侧不必再写 `entity.setUpdateTime(OffsetDateTime.now())`。

## 实施时间表

- 2026-07-25 init-1/init-2 DDL 更新（已执行）
- 2026-07-25 init-1 §八 INSERT 同步修复（status SMALLINT + 字段名）
- 2026-07-25 migrate-1-统一软删除规范.sql 升级到 7 节完整迁移
- 2026-07-25 init-3 改名 seed-1-默认AI业务数据.sql（按规范种子数据用 seed-* 前缀）
- 后续所有新表按此规范建表，Entity 继承 BaseAuditEntity（`OffsetDateTime` 类型）

## 历史

- 2026-07-25 用户提需求"软删除列都用 deleted 表示，全数据库通用"
- 2026-07-25 用户引用 `docs/DEVELOPMENT-STANDARDS.md`，要求按规范设计
- 2026-07-25 init-1/init-2 DDL 重写 + migrate-1 升级 + seed-1 重命名