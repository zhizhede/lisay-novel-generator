# 回归测试报告 (2026-08-16)

## 总览

| 指标 | 数值 |
|---|---|
| 总模块数 | 10 |
| 通过 | 3 (chapter / outline / project) |
| 失败 | 6 (worldview / character / material / workflow / export / llm) |
| 跳过 | 1 (chapter-outline 脚本不存在) |
| 总失败 case | 40+ |

## 失败根因分类

### A. 真实代码 Bug（3 个）—— 需要修复

#### Bug A1：`NovelCharacterService` 缺 `@AuditEvent` 注解

**现象**：`novel_event_log` 表只有 `novel_outline` 条目，无 `novel_character` 条目。

**根因**：对比 `NovelOutlineService` 已全面加 `@AuditEvent`（142 / 169 / 203 行），`NovelCharacterService.create / update / delete` 三个方法**全部未加**。这导致 character CRUD 业务事件**完全没审计**。

**对比代码**：
```java
// NovelOutlineService.java:142  ✅ 有
@AuditEvent(eventType = EventType.OUTLINE_CREATED, entityType = EntityType.OUTLINE, ...)
public Long create(...) { ... }

// NovelCharacterService.java  ❌ 没有
public Long create(NovelCharacterCreateFormReq form) { ... }
```

**测试引用**：`verify-p3-character.ps1 §G2 event_log has NOVEL_CHARACTER entries`。

#### Bug A2：`NovelCharacterDetailVO` 缺审计字段

**现象**：DB 中 `created_by=1, create_time=2026-08-15 19:12:02.909982+00` 实际写入正确，但 API 返回 VO 不包含这些字段，导致 C3.1/C4.1/C4.2 失败。

**根因**：VO 只暴露 13 个业务字段（id/projectId/name/nickname/characterType/.../status），未继承 `BaseAuditEntity` 公共字段。对比已修复的 `NovelProjectDetailVO`（刚补了 `version`），`NovelCharacterDetailVO` 同样需要补 `createdBy/updatedBy/createTime/updateTime/version`。

#### Bug A3：Jackson 默认 `FAIL_ON_UNKNOWN_PROPERTIES=true`

**现象**：前端误传未在 form 中定义的字段（如 PUT `{"name":"new"}` 给 UpdateFormReq 没有 name 字段）→ 直接抛 `2112 FIELD_FORMAT_INVALID`，到不了 service 层。

**根因**：`application.yml` 没配 `spring.jackson.deserialization.fail-on-unknown-properties=false`。`JacksonConfig` 自定义 mapper 也没禁用。

**测试引用**：`verify-p3-character.ps1 §B3 / §E1 / §E2 / §E3 / §E5`。

### B. 测试脚本 Bug（3 个）—— 不阻塞功能

#### Bug B1：`verify-p3-worldview.ps1` line 14 — Windows 路径下 `docker exec psql -f` 失败

脚本把 SQL 写入 `C:\Users\...\AppData\Local\Temp\tmpXXX.tmp`，然后 `docker exec -i pg-vector psql -f tmpXXX.tmp`。容器内 Linux 看不到 Windows 路径 → 静默失败 → `$out` 为空 → 后续判断全部错。

**正确做法**：用 stdin pipe `docker exec -i pg-vector psql -U postgres -d novel_generator <<< $Sql`。

#### Bug B2：`verify-p3-material.ps1` line 96-97 — Markdown 表格字符串 `\|` 解析错误

PowerShell 把 markdown 表格分隔符 `|` 解析为管道符。报错 `An empty pipe element is not allowed`。

**正确做法**：用 `@'...'@` here-string 包整个表格字符串，或把 `|` 转义为 `` "`|" ``（PS 反引号转义）。

#### Bug B3：`verify-p3-llm.ps1` — 缺 `scripts/.verify-p3-llm-config.json`

脚本 line 92 `throw "config missing"`。需要从 `verify-p3-llm-config.example.json` 复制并填 real apiKey。**当前环境无 LLM Provider，符合预期 skip**。

#### Bug B4：`verify-p3-workflow.ps1` line 127 — workflow definition 无 seed

`workflow definition list` 返回空数组 → 脚本抛 "workflow definitions not visible"。

**根因**：`novel_workflow_definition` 表**没 seed 数据**（P3-now 规划了 `@AuditEvent` + `AuditEventAspect` 切面 + EventType 枚举，但 workflow 模块本身是 P2-now 工作流引擎子模块，DB seed 留到 P4）。

**正确做法**：在 `init-110-novel-permissions.sql` 后补 `init-115-workflow-definitions.sql` seed 至少 2 个 stub workflow definition（如 `simple_generation` / `parallel_with_retry`）让脚本能跑。

### C. 测试 fixture Bug（1 个）

#### Bug C1：`verify-p3-export.ps1` — fixture 雪花 ID 不存在

脚本生成 `chapterId=1786821033048003` 直接 INSERT，但雪花 ID 走的是 `IdType.ASSIGN_ID`，**真实雪花 ID 应是 `2088704792...` 量级**（DB 中真实 chapter id 验证）。fixture 用的 ID 永远查不到 → `GET /chapters/{fixture-id}` 返 3000 INTERNAL_ERROR（selectById 找不到 → service 抛 6001，但 wrap 后被 trace 抛 3000）。

**正确做法**：fixture 走真实 INSERT 用 `default` 让 DB 生成 id，或跳过 fixture 直接用 `verify-p3-novel-pipeline.ps1` 跑出来的真实 chapter id。

### D. 环境已知限制（不修复）

1. **client01 / client02 账号未 seed**（verify-p3-character §G/H 跨用户 case 全部 Skip）
2. **LLM Provider 未配置**（verify-p3-llm 整体 fail + 流式 case 跑通业务部分）

## 修复优先级建议

| 优先级 | Bug | 工作量 | 影响 |
|---|---|---|---|
| 🔴 P0 | A3 Jackson fail-on-unknown | 1 行 yml | 误传字段 fail-fast 风险（前端同步更新最怕这个） |
| 🔴 P0 | A2 CharacterDetailVO 缺字段 | 加 5 行 + Converter 调 1 行 | 前端无法显示审计字段 / 无法做乐观锁冲突提示 |
| 🟡 P1 | A1 CharacterService 缺 @AuditEvent | 加 3 个注解 + import | 业务事件审计缺失（合规风险） |
| 🟢 P2 | B1 worldview docker exec | 5 行改 stdin pipe | 测试稳定性 |
| 🟢 P2 | B2 material markdown 表格 | 3 行转 here-string | 测试稳定性 |
| ⚪ P3 | B3 llm config | 用户手动 copy | 配置类 |
| ⚪ P3 | B4 workflow seed | 新增 1 个 SQL | P4 工作流子模块 |
| ⚪ P3 | C1 export fixture | 10 行改逻辑 | 测试稳定性 |

## 决策点

**A. 修完 3 个真实代码 Bug 后重跑回归**（预计 +5~8 case pass）

**B. 顺手修 3 个脚本 Bug**（再 +5 case pass）

**C. 都不修，只记录到 backlog**

**D. 修复 A1/A2/A3 + 重跑全套验证**

## 备注

本报告基于 **2026-08-16 11:xx** 的运行结果。后端在 `localhost:8080` 在线，DB `pg-vector/novel_generator` 容器 Up 11+ 小时。前 3 个 verify-p3 模块（chapter / outline / project）全绿，说明 DDL + Mapper + Service 主体代码**功能正常**，回归发现的 3 个真实 Bug 都是**遗漏型 bug**（忘了加注解 / 忘了加字段），不是架构性问题。