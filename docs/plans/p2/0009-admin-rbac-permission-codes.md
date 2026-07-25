# ADR-0009: Admin 鉴权 12 个细粒度权限码

- **状态**：已通过
- **决策日期**：2026-07-24
- **决议人**：用户 + 助手（grilling 第 5 轮）
- **影响范围**：P2 全部 Admin CRUD 端点 + `sys_permission` 表 INSERT

---

## 1. 背景

P2 引入 AI 配置管理（`ai_provider_config` / `ai_model_config`），需要 Admin CRUD 端点（增删改查 + 重载 + 状态查询）。

项目已有 RBAC 体系（`@RequiresPermission` 注解 + `sys_permission` 表 + `AuthInterceptor` 拦截 + `DataScopeAspect` 数据隔离），P2 必须沿用同一体系，避免引入新鉴权基础设施。

需决定权限码的粒度。

## 2. 候选方案

| 方案 | 鉴权方式 | 与现有 RBAC 兼容 | 工时 |
|---|---|---|---|
| **① 复用 `@RequiresPermission`（沿用项目风格）** | 12 个 `ai:xxx:yyy` 权限码，分散到各 Controller 方法 | ✅ 100% | 0.5 天 |
| **② 单独 API Key 头** | `X-Ai-Admin-Key: $AI_ADMIN_API_KEY` 环境变量校验 | ❌ 破坏 RBAC 体系；审计不到用户 | 0.3 天 |
| **③ 粗粒度 1 个码 `ai:admin`** | `@RequiresPermission("ai:admin")` 一码包揽 | ⚠️ 与现有粒度不一致 | 0.2 天 |
| **④ 混合：RBAC + API Key（CLI 工具用）** | HTTP 用 RBAC；CLI 迁移工具用 API Key | ✅ 但增加复杂度 | 0.8 天 |

## 3. 决策

**选定方案 ①（复用 `@RequiresPermission` 12 个细粒度权限码）**。

理由：

1. **项目已有 35+ 个权限码**（`admin:user:list/.../assign-role`、`admin:role:list/.../assign-permission`、`admin:novel:list/review`），沿用零成本。
2. **SUPER_ADMIN 角色继承**——P2 新增的 `ai:xxx:yyy` 权限码会被 SUPER_ADMIN 自动继承，无需额外配置角色。
3. **细粒度优于粗粒度**——审计日志能记录到"谁改了什么"，符合 P0 报告反复强调的"可审计"。
4. **② API Key 方案**：API Key 鉴权脱离 UserContext，**审计不到用户**——决策存档 ID:37122814 反复强调"审计复用"，API Key 直接打脸这条。
5. **④ 混合方案**：P2 是 PoC，不需要 CLI 工具，迁移工具通过 Admin HTTP 端点触发即可。

## 4. 权限码清单（沿用 `init.sql:204-220` 模式 + 500 ID 段）

```sql
-- AI 配置管理（P2 新增）
(501, 'ai:provider:list',         '查看 provider 列表',         1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0),
(502, 'ai:provider:create',       '创建 provider',              1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0),
(503, 'ai:provider:update',       '更新 provider',              1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0),
(504, 'ai:provider:delete',       '删除 provider',              1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0),
(505, 'ai:model:list',            '查看 model 列表',            1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0),
(506, 'ai:model:create',          '创建 model',                 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0),
(507, 'ai:model:update',          '更新 model',                 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0),
(508, 'ai:model:delete',          '删除 model',                 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0),
(509, 'ai:config:reload',         '热重载配置',                 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0),
(510, 'ai:encrypt:status',        '查看加密状态',               1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0),
(511, 'ai:encrypt:migrate',       '触发密钥版本迁移（运维级）',   1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0),
(512, 'ai:audit:read',            '查看配置审计日志',           1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0),
ON CONFLICT (id) DO NOTHING;
```

ID 段从 **500** 开始，避开已有 100/200/300/400 段（user/role/novel/dashboard）。

## 5. 端点 → 权限码映射

| HTTP 端点 | 方法 | 权限码 |
|---|---|---|
| `/api/admin/ai/provider/list` | GET | `ai:provider:list` |
| `/api/admin/ai/provider/create` | POST | `ai:provider:create` |
| `/api/admin/ai/provider/{code}` | PUT | `ai:provider:update` |
| `/api/admin/ai/provider/{code}` | DELETE | `ai:provider:delete` |
| `/api/admin/ai/model/list` | GET | `ai:model:list` |
| `/api/admin/ai/model/create` | POST | `ai:model:create` |
| `/api/admin/ai/model/{code}` | PUT | `ai:model:update` |
| `/api/admin/ai/model/{code}` | DELETE | `ai:model:delete` |
| `/api/admin/ai/config/reload` | POST | `ai:config:reload` |
| `/api/admin/ai/config/reload/{code}` | POST | `ai:config:reload` |
| `/api/admin/ai/encrypt/status` | GET | `ai:encrypt:status` |
| `/api/admin/ai/encrypt/migrate` | POST | `ai:encrypt:migrate` |
| `/api/admin/ai/audit/recent` | GET | `ai:audit:read` |
| `/api/admin/ai/audit/{traceId}` | GET | `ai:audit:read` |

12 个权限码 + 14 个端点（部分端点共享权限码）。

## 6. SUPER_ADMIN 角色继承

`init.sql` 已定义 SUPER_ADMIN 角色继承所有权限码（需在角色-权限关联表 `sys_role_permission` 中确认）。P2 新增的 12 个权限码 INSERT 后，SUPER_ADMIN 自动包含——但需在 P2 验证步骤中测试"用 SUPER_ADMIN 账号调用 14 个端点全部通过"。

## 7. 与 P0/P1 报告的兼容性

- **P0.6 import 通配**：每个新加的 Controller 方法要严格 import 单个 `@RequiresPermission`，不引通配
- **P0.6 TODO 责任人**：P2 期间不引入 `// TODO`，所有未完成项放到 `docs/plans/p2/followup.md`
- **P0.7 PR_TEMPLATE DoD**：每条权限码必须在 `init.sql` + Java enum/常量 + Controller 三处一致

## 8. 负面影响

- **权限码数量膨胀**——12 个新权限码使总数从 35+ 增至 47+。P3+ 评估"是否引入权限码前缀分类"（如 `ai.*` / `admin.*` / `client.*` 用命名空间分组）。
- **SUPER_ADMIN 角色继承的隐性依赖**——若未来修改 SUPER_ADMIN 角色使其不继承所有权限码，P2 鉴权会失效。需在 P3+ 引入"显式权限继承"机制。

## 9. 关联 ADR / 文档

- **被引用方**：
  - ADR-0004（P2 范围边界）
  - ADR-0008（Loader 完整机制，加密状态端点复用此鉴权）
- **上游文档**：
  - `init.sql:204-220`（已有权限码格式）
  - `@RequiresPermission.java`（已有注解定义）
- **下游文档**：`2026-07-24-p2-ai-config-dbization.md`（P2 主计划）

## 10. 备注

P2 12 个权限码的粒度参考已有 `admin:user:*` / `admin:role:*` / `admin:novel:*` 三组（每个 entity 4-6 个操作码）。P2 的 AI 配置管理按"实体 × CRUD + 运维操作"维度拆分，与现有惯例一致。

未来若需进一步细分（如按 provider 类型拆 `ai:provider:openai-compatible:create`），需评估"权限码数量爆炸"与"业务安全性"之间的平衡。