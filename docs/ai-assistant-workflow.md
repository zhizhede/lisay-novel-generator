# AI 助手工作流程（避免重复发生 Day 2 类 bug）

> 目的：固化"写代码前摸底调研 / 写代码后完整性扫描"的纪律，把 8 类常见 bug 消灭在源头。
> 适用范围：所有 AI 助手生成的代码改动（不论规模）。
> 修订：2026-07-28，基于 P3 Day 2 复盘。

---

## 一、Day 2 复盘的 8 个 bug（按发生顺序）

| # | bug | 根因 | 应该在哪个阶段发现 |
|---|---|---|---|
| 1 | `novel_event_log` 缺 `version` 列 | 加字段时只改单文件 | DDL 改动后做**全表扫描** |
| 2 | `event_payload JSONB` 类型不匹配 | 改类型时只改 DDL | 改类型后 grep 所有写入点 + 检查 GIN 索引 |
| 3 | `project_id NOT NULL` 与 `@AuditEvent` 冲突 | 业务注解漏写 + DDL 没兼容性兜底 | 业务注解改动后 grep 所有调用点 |
| 4 | 前端 `resp.data.xxx` 访问错 | 没看现有同类页面的访问约定 | 写前端前 grep 同类文件 |
| 5 | `PasswordUtil` RSA 强制明文比对 | 没看工具的 verify 实现 + 没测 BCrypt hash | 工具类改动前看实现 + 用真实场景 curl |
| 6 | Vite 端口飘移 | 没看 Vite 文档 server.* 配置 | 配置改动前 grep 文档 |
| 7 | `AuditEventAspect` `#result` SpEL 变量没注册 | 没看 Spring `@AfterReturning` 标准变量名 | AOP 切面写完后用 SpEL 真实路径单测 |
| 8 | `@AuditEvent` 3 处漏写 `projectIdSpel` | 注解改动只改一处没扫全部 | 注解/字段改动后**全文搜索全部调用点** |

**8 个 bug，6 个是"写代码前没调研"，2 个是"写代码后没扫描"**。

---

## 二、写代码前：摸底调研清单（必做）

### 2.1 接到任务的 5 步开局

```
1. 读规约对应章节（DEVELOPMENT-STANDARDS / lisay-govel-generator开发规约.md）
   - 找 type 字段（如 "SQL" / "DO" / "audit"）对应章节
   - 确认规约的"硬约束 / 红线 / 自检清单"是哪些

2. grep 现有同类实现
   - 改前端组件？grep 同类组件文件
   - 加后端 Service？grep 同模块的 Service
   - 改 DDL？grep 同模块的 DDL 风格
   - 加注解？grep 同类注解的所有使用

3. 看历史 commit 的同类实现
   - git log --oneline --all | grep "<同类 type>"
   - 看最近 3 个 commit 的 message + 文件变更范围

4. 看官方文档 / 第三方库的"陷阱参数"
   - Vite / Webpack / MyBatis-Plus / Spring AOP 等都有"默认不安全"的参数
   - 例如：MyBatis-Plus 乐观锁必须显式注册 Interceptor

5. 列"硬约束清单"
   - 把 §1 / §3 / §5 的相关红线贴到 todo 上方
   - 写代码时一条条核对
```

### 2.2 规约红线清单（项目级）

每次接到任务，先 grep 这些字符串确认是否触红线：

| 触红线场景 | grep 字符串 |
|---|---|
| 加 DO | `extends BaseAuditEntity` + 类名带 `DO` 后缀 |
| 加 Mapper | `extends BaseMapper<XXX>` + 路径在 `persistence/mapper/` |
| 加 Service | `@Service` + 路径在 `<domain>/service/` + 不直接持有 Mapper |
| 加 Controller | `@RestController` + 只依赖 Service 不持 Mapper / DO |
| 加 VO | `@Value + @Builder(toBuilder=true)` + 路径 `api/vo/` |
| 加 FormReq | `@Data + @Valid` + 路径 `api/form/` |
| 加 @AuditEvent | 必填 eventType / entityType + 推荐 entityIdSpel / projectIdSpel |
| 加 @Transactional | 注意嵌套 + REQUIRES_NEW 边界 |
| 改 DDL | 必带 `IF NOT EXISTS` / `DROP IF EXISTS` + COMMENT ON |

---

## 三、写代码后：完整性扫描清单（必做）

### 3.1 5 个反向检查

```
1. grep 自己写的代码是否触犯规约红线
   - 例：加 @AuditEvent → grep 项目里所有 @AuditEvent → 确认都有 projectIdSpel
   - 例：加 DO 字段 → grep 所有继承 BaseAuditEntity 的 DO → 确认字段对齐

2. 用真实场景反向验证
   - 后端：curl 真实接口 + 看 DB 表
   - 前端：浏览器 DevTools 看 Network / Console
   - 不只"mvn compile 通过"或"单测通过"

3. DDL 改动的影响面扫描
   - 改 1 张表 → 找该表的所有 Mapper / Entity / Service / 触发器 / 索引
   - 加 1 列 → grep 所有 INSERT 字段名 / SELECT 列名是否漏改
   - 改类型 → 检查所有 Java 写入点（String vs Number vs JSON）

4. 配置改动的"默认值陷阱"扫描
   - Vite / Spring Boot / MyBatis-Plus / 数据库 都有默认不安全配置
   - 例：strictPort, OptimisticLockerInnerInterceptor, logic-delete-field

5. 临时文件清理
   - 临时调试日志、测试用 SQL、help files → commit 前 delete_file
```

### 3.2 提交前 5 分钟自检（对应规约 §5.4）

| # | 自检项 |
|---|---|
| 1 | 改动对应规约 §X.Y？是否触红线？ |
| 2 | DDL 改动全表扫描过？ |
| 3 | 真实接口 curl 验证过？ |
| 4 | 单测覆盖到 corner case（包括第三方库"陷阱"）？ |
| 5 | 临时文件已清理？ |

---

## 四、复盘机制

每次"修 bug"时，反思 3 个问题：

```
Q1: 这个 bug 在哪个阶段应该被发现？（调研？扫描？自检？）
Q2: 我跳过了哪个清单项？
Q3: 下次类似改动时，怎么把这个 bug 提前发现？
```

把答案写到 commit message 的 body 里，让 git log 成为"教训库"。

---

## 五、配套工具

| 工具 | 作用 | 接入位置 |
|---|---|---|
| `commitlint` | 提交时校验格式，**不合规禁止提交** | Husky `commit-msg` 钩子（待 P3 接入） |
| `lint-staged` | 仅对暂存区文件跑 lint / format | Husky `pre-commit`（待 P3 接入） |
| `mvn test -Dtest='!*IntegrationTest'` | 跑全量单测（不含 IT） | Day 2 checkpoint 验证 |
| `mvn test -Dtest=<IT>` | 单独跑集成测试（依赖 DB） | 涉及业务改动必跑 |
| `curl + docker exec psql` | 真实接口 + DB 反向验证 | 涉及 API 改动必跑 |

---

## 六、修订记录

| 日期 | 修订 |
|---|---|
| 2026-07-28 | 初版：基于 P3 Day 2 复盘，固化"摸底调研 + 完整性扫描"两阶段纪律 |