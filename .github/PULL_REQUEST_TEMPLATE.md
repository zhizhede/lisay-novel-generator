<!--
  PR 模板 · 关联规范：docs/plans/2026-07-22-ai-framework-p0-implementation.md §P0.7
  提交前请删除本注释段。
-->

## 概要
<!-- 一句话说明这个 PR 解决了什么问题；3 行内说清楚：做了什么 / 为什么 / 影响范围 -->
-

## 关联文档
<!-- 勾选关联的 plan / design doc / issue -->
- [ ] 设计文档：[`2026-07-22-ai-framework-design.md`](../../docs/plans/2026-07-22-ai-framework-design.md)
- [ ] P0 实现指南：[`2026-07-22-ai-framework-p0-implementation.md`](../../docs/plans/2026-07-22-ai-framework-p0-implementation.md)
- [ ] P1 实现指南：[`2026-07-22-ai-framework-p1-implementation.md`](../../docs/plans/2026-07-22-ai-framework-p1-implementation.md)
- [ ] Issue / JIRA：#____

## 涉及范围
<!-- 勾选本次 PR 的 Phase + 模块 -->

**Phase**：
- [ ] P0 基建
- [ ] P1 核心骨架
- [ ] P2 Tool + 权限
- [ ] P3 RAG + 知识库
- [ ] P4 单测
- [ ] 其它（说明）：____

**模块**：
- [ ] auth（admin / client / shared）
- [ ] common（jwt / result / util / annotation / context）
- [ ] ai（skill / llm / rag / embedding / router）
- [ ] module（业务模块）
- [ ] 文档（docs/）
- [ ] 前端（generator-admin-ui / generator-client-ui）

**类型**：
- [ ] feat（新功能）
- [ ] fix（修复）
- [ ] refactor（重构）
- [ ] test（测试）
- [ ] docs（文档）
- [ ] chore（杂项）

## 13 条铁律自检（必填）

> 设计文档 Part 7 列出的 13 条铁律，每条都必须回答 ✓ / ✗ / N/A。

| # | 铁律 | 自检 |
|---|------|------|
| 1 | 所有失败路径使用 `ResultCode` + `BizException` | ☐ |
| 2 | Controller 返回 `Result<T>`，不直接抛 5xx | ☐ |
| 3 | 业务表有 `deleted` + `version` 字段 | ☐ |
| 4 | `rag_config` 仅在 `enable_rag=TRUE` 时必填 | ☐ |
| 5 | DDL 用 `CREATE TABLE IF NOT EXISTS` 幂等 | ☐ |
| 6 | 异常路径用 `log.warn/error`，不 `printStackTrace` | ☐ |
| 7 | 公开方法有 Javadoc | ☐ |
| 8 | 单测用 AAA + Given-When-Then + AssertJ | ☐ |
| 9 | 实体/DTO 用 `@Builder` + 不可变优先 | ☐ |
| 10 | 无通配 import，无 `e.printStackTrace()` | ☐ |
| 11 | TODO 带 `(责任人, 工单号)` | ☐ |
| 12 | 一个 Phase 一个或多个独立 commit | ☐ |
| 13 | README / ADR 同步更新 | ☐ |

## DoD 自查

- [ ] `mvn compile -DskipTests` BUILD SUCCESS
- [ ] `mvn test` 全绿
- [ ] `grep -rn "import.*\*;" src/main/java` = 0 命中
- [ ] `grep -rn "System\.out\.print\|printStackTrace" src/main/java` 仅命中 CLI 工具（如 `RsaKeyGenerator`）
- [ ] 关键 DTO/实体有单测（覆盖率 ≥ 80%）
- [ ] 没有遗留无责任人 TODO

## 验证命令

<!-- 贴上 reviewer 可以一键复现的验证命令 -->

```bash
# 示例
mvn -q -DskipTests compile
mvn -q test -Dtest=AiFoundationP0AcceptanceTest
```

## 风险与回滚

<!-- 描述本次 PR 的潜在风险点 + 回滚方案；如涉及 DDL，需附 rollback SQL -->

**风险**：
-

**回滚**：
- [ ] 仅代码变更，无需 DDL 回滚
- [ ] 涉及 DDL，rollback SQL 如下：

```sql
-- 写在这里
```

---

**关联 commit**：`feat(ai): ...` / `fix(...): ...` 等
**关联 Phase**：P0 / P1 / P2 / ...