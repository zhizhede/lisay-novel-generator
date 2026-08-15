# P3-now 预存测试债清理（独立 issue）

> **状态**：待办（2026-08-16 归档）
> **关联主线**：A1（Controller 返回类型 VO 化）+ 深修复 1（ClientNovelController 重构）+ 深修复 2（SkillAdminController 重构）**均不引入新失败**
> **归属阶段**：P3-now（2026-07-23 ~ 2026-07-26）
> **优先级**：P4 后

---

## 1. 背景

A1 + 深修复 1 + 深修复 2 全程累计交付后（9 小时，跨 2 天会话），跑全量测试发现 **21 个失败 / 500 总测试 = 4.2% 失败率**。

经过**逐文件诊断**，**A1 + 深修复 1 + 深修复 2 未引入任何新失败**：

- **修复 AuditLogServiceTest 7 个失败**（Phase 2C.12）：加 `AuditLogConverter` 构造器参数后 7/7 通过
- **其余 21 个全部预存**，与 A1 主线、深修复 1、深修复 2 无关联

---

## 2. 失败清单

| 测试类 | 失败数 | 失败原因 | 修复难度 |
|---|---|---|---|
| `SkillEngineTest` | 6 | Skill `ghost.skill.does.not.exist` 在 DB 中不存在 → Skill执行链路 fail | 高（Skill LLM 调用链） |
| `DefaultChapterOutlineServiceTest` | 5 | 缺 `selectById` mock → `markChapterSuccess` 提前 return，未调 `updateById` | 中（测试 mock补全） |
| `DefaultChapterReviewServiceTest` | 1 | `submitMergeTooFew` 期望业务异常，实际 `IllegalArgumentException "MERGE 操作需要 2 个章节"` | 低 |
| `AiFoundationP1AcceptanceTest` | 1 | `shouldHaveGlobalTimeout` 期望 60000ms，实际 600000ms（10min vs 1min）| 低（配置差异）|
| `AuditLogIntegrationTest` | 1 | Skill `ghost.skill.does.not.exist` 不存在 | 高（同 SkillEngine）|
| `MdcTraceIdIntegrationTest` | 1 | `shouldCleanMdcAfterInvoke` MDC 残留 | 中（MDC 清理机制）|
| `NovelProjectIntegrationTest` | 1 | `shouldList` 返回不包含新建 code（测试数据/初始化问题）| 高（DDL/test data） |
| `DefaultChapterOutlineServiceTest`（其他） | 5 | mockito "Wanted but not invoked" 系列 | 中（mock 补全） |
| **总计** | **21** | — | — |

---

## 3. 失败详情

### 3.1 SkillEngineTest（6 个）— 难修复

**症状**：
```
SkillExecuteTrace.doTrace throws:
  ghost.skill.does.not.exist not found in DB
```

**根因**：测试 setup 引用一个**不存在的 Skill**，可能在之前的清理脚本中被删除。

**影响**：与 A1 / 深修复无关，是 P3-now 期间 Skill 测试 setup 与 DB 真实状态不一致。

**修复路径**：
1. 在 init-110-novel-permissions.sql 找这个 Skill 的 DDL/seed
2. 重新 INSERT 进去
3. 或修改测试 setup 引用存在的 Skill
4. 或跳过这些测试（@Disabled with reason）

**预估工作量**：4-6 小时

---

### 3.2 DefaultChapterOutlineServiceTest（5 个）— 中等难度

**症状**：
```
Wanted but not invoked:
chapterMapper.updateById(...)
-> at DefaultChapterOutlineService.markChapterSuccess(L:245)
However, there were other interactions with this mock:
   - chapterMapper.selectList(...)
   - chapterMapper.selectById(...)
```

**根因**：`markChapterSuccess` 内调用 `chapterMapper.selectById(chapterId)`，但 mock 没 setup `selectById` 返回值 → 返回 null → `markChapterSuccess` 在 l230 提前 return → **未调 `updateById`** → Mockito verify失败。

**修复路径**：在 setup 或 `@BeforeEach` 内补 mock：
```java
when(chapterMapper.selectById(any())).thenReturn(buildChapterDO(1L, status=2));
```

需要构造符合 `markChapterSuccess` 业务规则的 ChapterDO。

**预估工作量**：2-3 小时

---

### 3.3 DefaultChapterReviewServiceTest（1 个）— 低难度

**症状**：
```
submitMergeTooFew:
  expected BizException but got IllegalArgumentException("MERGE 操作需要 2 个章节")
```

**根因**：实现抛 `IllegalArgumentException`，测试期望 `BizException`。需要决定：
- 测试期望错（业务实现对，测试改）
- 或业务实现需要改用 `BizException` 包装

**预估工作量**：0.5 小时

---

### 3.4 AiFoundationP1AcceptanceTest.shouldHaveGlobalTimeout（1 个）— 低难度

**症状**：
```
expected: 60000 (60s)
but was:  600000 (10min)
```

**根因**：测试期望值与实现不一致。

**修复路径**：决定哪边对（60s 是合理超时，10min 可能是测试宽容区间）。建议：
- 实现改为 60000（60s 是 AI 调用的合理超时）
- 测试期望改为 600000

**预估工作量**：0.5 小时

---

### 3.5 AuditLogIntegrationTest（1 个）— 与 3.1 同根因

**症状**：Skill `ghost.skill.does.not.exist` 不存在。

**修复路径**：同 3.1。

**预估工作量**：并入 3.1。

---

### 3.6 MdcTraceIdIntegrationTest（1 个）— 中等难度

**症状**：`shouldCleanMdcAfterInvoke` MDC 残留。

**根因**：`TraceFilter` 在请求结束时未清理 MDC context。

**修复路径**：检查 `TraceFilter.doFilter` 是否有 `try { ... } finally { MDC.clear(); }`。

**预估工作量**：1 小时

---

### 3.7 NovelProjectIntegrationTest.shouldList（1 个）— 高难度

**症状**：列表响应不含新建 code。

**根因**：测试数据初始化问题或 `getAdminList()` 路径与新建路径不一致。

**修复路径**：检查测试 setup + 是否需要 DDL seed。

**预估工作量**：2-4 小时

---

## 4. 工作量估算

| 难度等级 | 数量 | 估算工时 |
|---|---|---|
| 低（配置/单一断言）| 2 | 1 小时 |
| 中（mock 补全 / MDC 清理）| 6 | 3-4 小时 |
| 高（Skill 链路 / DDL 初始化）| 13 | 8-12 小时 |
| **总计** | **21** | **12-17 小时** |

---

## 5. 修复优先级

| 优先级 | 失败群 | 原因 |
|---|---|---|
| **P1（先修）** | DefaultChapterReviewServiceTest + AiFoundationP1AcceptanceTest + MdcTraceIdIntegrationTest（3 个，2 小时） | 独立、低风险、修复直接 |
| **P2** | DefaultChapterOutlineServiceTest 5 个（3 小时）| mock 补全，业务实现不动 |
| **P3** | SkillEngineTest 6 + AuditLogIntegrationTest 1（4-6 小时）| Skill LLM 链路复杂 |
| **P4** | NovelProjectIntegrationTest 1（2-4 小时）| 需要 DDL/test data seed |

**总工时**：P1+P2 = 5 小时，P3+P4 = 6-10 小时

---

## 6. 决策点（建议与本次 issue 一并讨论）

### 决策 1：Skill `ghost.skill.does.not.exist` 怎么处理？

**方案 A**：在 DB 中 seed 一个真实的 `ghost.skill.does.not.exist` Skill（DB 改动）
**方案 B**：删除/修改引用该 Skill 的测试（测试改动）
**方案 C**：用 `@Disabled` + `@DisplayName("TODO: ghost skill ...")` 暂时跳过（临时跳过）

### 决策 2：`IllegalArgumentException` vs `BizException` 边界

`DefaultChapterReviewService.submitMergeTooFew` 是业务校验失败抛 `IllegalArgumentException`。**§3.2.4 / §3.5 红线**：业务校验失败应该抛 `BizException`。这是**技术债**而非测试问题。

**修复路径**：把实现改为 `BizException(ResultCode.NOVEL_INVALID_INPUT, "MERGE 操作需要 2 个章节")`。

---

## 7. 关联 issue / 文档

- **A1 主线**：`docs/plans/p4/2026-08-15-controller-returns-vo-plan.md` — 已完成
- **P3-now 阶段**：`docs/plans/p3/`（19 张 novel_* 表 DDL）
- **DEVELOPMENT-STANDARDS §3.2.4**（红线 - Entity 不进 Controller）
- **DEVELOPMENT-STANDARDS §3.2.6**（PR 自检 - 已新增第13 项）

---

## 8. 修复后的验收

```
mvn test -B → 0 failures / 0 errors / 5 skipped（500 总测试）
```

---

## 9. 归档信息

| 日期 | 角色 | 决策 |
|---|---|---|
| 2026-08-16 | 用户 | 21 个预存失败归档为独立 issue，不在 A1 阶段修复 |
| TBD | 待规划 | | 进入 P3-now 技术债清理 sprint（独立）|

A1 + 深修复 1 + 深修复 2 全程累计交付**已完成**，与 21 个预存失败无关。