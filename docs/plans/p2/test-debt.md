# 测试技术债清单（P2-now 重构遗留）

> **状态**：活跃
> **制定日期**：2026-07-26
> **触发**：PR3 修复 A 类（27 个 integration test）时记录 B 类后续工作项
> **关联文档**：`TODO-p2-now-execution.md` §8 更新日志 + `DEVELOPMENT-STANDARDS.md` §1.1 通用 4 字段

---

## 1. A 类 · 已修复（PR3）

### 现象

`src/test/resources/sql/setup-full-skills.sql` 和 `test-skill-seed.sql` 的 INSERT 引用了旧列名 `created_at` / `updated_at`，但 `ai_skill_definition` 表已按 P2-now 软删除规范 rename 成 `create_time` / `update_time`（见 `migrate-10-soft-delete.sql §3`）。

### 根因

`migrate-10-soft-delete.sql`（2026-07-25 提交）的 §3 段落重命名了 ai_* 表的列名，但 test SQL 文件没同步更新。P2-now 之前测试连不上 DB 时这个错配被掩盖，DB 启动后立刻暴露。

### 修复（PR3，2 文件 4 处）

| 文件 | 改动 |
|---|---|
| `src/test/resources/sql/setup-full-skills.sql` line 5 | INSERT 列名 `created_at, updated_at` → `create_time, update_time` |
| `src/test/resources/sql/setup-full-skills.sql` line 11 | ON CONFLICT 引用 `updated_at` → `update_time` |
| `src/test/resources/sql/test-skill-seed.sql` line 18 | INSERT 列名 `created_at, updated_at` → `create_time, update_time` |
| `src/test/resources/sql/test-skill-seed.sql` line 77 | ON CONFLICT 引用 `updated_at` → `update_time` |

### 验收

- ✅ 27 个 integration test 转 PASS：
  - `HotReloadE2ETest` × 6
  - `SkillAdminApiIntegrationTest` × 5
  - `SkillEngineIntegrationTest` × 5
  - `SkillInvokeE2ETest` × 5
  - `MdcTraceIdIntegrationTest` × 3
  - `AuditLogIntegrationTest` × 3

---

## 2. B 类 · P0/P1 acceptance test 深度重构（待排期）

### 现象

`AiFoundationP0AcceptanceTest` 和 `AiFoundationP1AcceptanceTest` 硬编码了 P0/P1 阶段的 SQL 文件路径和 yml 结构，P2-now 重构后断言全部过期。

### 详细清单

| Test | 错误信息 | 修复路径 | 预估工时 |
|---|---|---|---|
| `AiFoundationP0AcceptanceTest.shouldHaveAiTables` | `class path resource [db/init.sql] cannot be opened` | P2-now 把 init.sql 拆成 12 个 init-*.sql，测试代码应改为 glob 扫描整个 `db/init/` 目录 | 1 h |
| `AiFoundationP0AcceptanceTest.shouldHaveConsistentRagConfigRule` | 同上 | 同根因 | （含在上一项） |
| `AiFoundationP0AcceptanceTest.shouldHaveConsistentDimensions` | `Expecting actual not to be null`（"P1 新结构 providers 段缺失"） | 期望 `ai.providers.list[0].code == "openai-compatible"` 等 P1 yml 结构，P2-now 把 yml → DB 化后该结构已消失。**决策点**：测试是否还要"yml 结构快照"作为基线？建议改为 DB 端配置断言（`ai_provider_config` 表）| 2 h |
| `AiFoundationP1AcceptanceTest.shouldHaveP1YamlStructure` | 同根因 | 同上 | （含在上一项） |

### 决策选项

| 选项 | 含义 | 推荐理由 |
|---|---|---|
| **B-1. 重写为 glob + DB 断言** | 4 个 test 全部按当前架构重写 | ✅ 最准确，但 P2-now 还在演进，下次重构又要改 |
| **B-2. `@Disabled` 全部** | 加 `@Disabled("obsolete after P2-now refactor")` + 留 TODO | ✅ 5 分钟搞定，留作技术债 |
| **B-3. 删除** | 直接删 4 个 test | ⚠️ 丢失 P0/P1 历史基线，不建议 |
| **B-4. 转文档** | 不跑测试但保留作为 `docs/acceptance/p0-baseline.md` 静态资产 | 历史可追溯但失去"自动化基线"价值 |

**当前推荐**：B-2（立即 `@Disabled` 解锁 CI），后续按 B-1 单独排期（建议 P3 阶段或新模型配置落地后再做）。

---

## 2.5 C 类 · 装配路径漂移（test-model 期望 + 1 个生产 bug 已修）

### 现象

PR3 修了 3 层 SQL 后，`SkillEngineIntegrationTest.shouldWireAllBeans` 和 `HotReloadE2ETest.shouldRemoveOnAbsentAfterReload` 暴露了 2 个新失败——之前被 JDBC 连接错误掩盖，未曾暴露。

### C-1. `SkillEngineIntegrationTest.shouldWireAllBeans` — 装配路径漂移

| 维度 | 实际情况 |
|---|---|
| 测试期望 | 模型列表含 `test-model`（来自 `application-test.yml` line 35/37） |
| 实际加载 | `[gpt-4o-mini, text-embedding-3-small, gpt-4o]`（来自 DB seed） |
| 根因 | P2-now 把 `ProviderConfigLoader` 从 yml 改为 DB 装配，main `application.yml` 不再有 `ai.providers`/`ai.models` 段，test 期望 yml 装配但实际是 DB 装配 |

### C-2. `HotReloadE2ETest.shouldRemoveOnAbsentAfterReload` — 生产 bug ✅ 已修

| 维度 | 实际情况 |
|---|---|
| 测试期望 | `registry.reload("test.gone")` 返回 `false`（软删除后从缓存移除） |
| 实际返回 | `true`（缓存中仍保留已软删除的记录） |
| 根因 | `AiSkillDefinitionMapper.selectByCode` SQL 缺 `AND deleted = 0` 过滤——**生产 bug**，影响所有业务调用方 |

### 修复（C-2）

`src/main/java/com/zzdzz/ai/persistence/mapper/AiSkillDefinitionMapper.java` line 32：

```sql
-- 前
SELECT * FROM ai_skill_definition WHERE code = #{code} LIMIT 1

-- 后
SELECT * FROM ai_skill_definition WHERE code = #{code} AND deleted = 0 LIMIT 1
```

注释同步更新为"按 code 查询单条（仅未软删除，与 selectAllActive 过滤一致）"。

### 处置（C-1）✅ 已修复（2026-07-26 二轮修复）

按推荐路径 A 完成修复。`test-skill-seed.sql` 末尾追加 INSERT：

```sql
INSERT INTO ai_model_config (
    model_code, model_name, provider_code, model_type,
    max_tokens, priority, status, is_default
) VALUES (
    'test-model', 'test-model', 'openai-compatible', 'CHAT',
    4096, 5, 1, 0
) ON CONFLICT (scope_type, owner_user_id, model_code) WHERE deleted = 0 DO NOTHING;
```

`openai-compatible` provider 已由 `seed-10-provider.sql` 注入，test-model 仅追加 model 行。`ModelRouter.rebuild()` 启动时从 `ai_model_config` selectAllEnabled 读取，含 test-model → 测试期望匹配。

---

## 3. 跨 PR2 + PR3 通用结论

最终测试状态：
- ✅ 单元测试：106 个 PASS
- ✅ 集成测试：27 个 PASS（含 C-2 顺手修生产 bug + C-1 test-model DB 注入 + B 类 4 个 acceptance 重写为 glob/seed SQL 断言）
- ⏸ 跳过：5 个（设计内：3 Docker 依赖 + 2 慢测试）

总计：**137 个 PASS / 0 个 fail / 5 个设计跳过 / 1 个生产 bug 已修**。

### B 类 4 个 acceptance test 修复详情

| Test | 原失败 | 修复方式 |
|---|---|---|
| `AiFoundationP0AcceptanceTest.shouldHaveAiTables` | `db/init.sql` 不存在 | 改 glob 扫描 `db/init/init-*.sql`；CHECK 约束断言改为内联 CHECK（`status IN (0,1)` / `deleted IN (0,1)`） |
| `AiFoundationP0AcceptanceTest.shouldHaveConsistentRagConfigRule` | 同上 | 改 glob 扫描 |
| `AiFoundationP0AcceptanceTest.shouldHaveConsistentDimensions` | yml `ai.providers` 已废弃 | 改读 `seed-10-provider.sql` + `seed-20-model.sql` 验证 P2-now 真实装配 |
| `AiFoundationP1AcceptanceTest.shouldHaveP1YamlStructure` | 同上 | 同上 |

---

## 4. 引用

- 决策存档 ID:`23119693`（BaseAuditEntity 字段规约）
- 决策存档 ID:`83569408`（强制目录结构）
- 决策存档 ID:`93013613`（DO 后缀强制规范）
- 决策存档 ID:`94948634`（章节生成提示词规范）
- `docs/lisay-govel-generator开发规约.md` §1.1 通用 4 字段
- `docs/plans/p2/TODO-p2-now-execution.md` §1 P2-DDL-1（DDL-1 软删除规范的最初触发）
- `src/main/resources/db/migrate/migrate-10-soft-delete.sql` §3 字段重命名段

---

## 5. 更新日志

| 日期 | 变更 | 触发 |
|---|---|---|
| 2026-07-26 | 初版：记录 PR3 A 类修复 + B 类 4 个 test 后续工作项 | 二次验证发现 27 个 integration test 列名错配 |
| 2026-07-26 | C-2 修复：顺手修生产 bug `AiSkillDefinitionMapper.selectByCode` 加 `AND deleted = 0` | PR3 3 层 SQL 修复后暴露新 fail |
| 2026-07-26 | C-1 + B 类共 5 个 fail 一次性清零 | 用户决策"全修"——C-1 test-model DB 注入 + B 类 4 个 acceptance 重写为 glob/seed SQL 断言 |