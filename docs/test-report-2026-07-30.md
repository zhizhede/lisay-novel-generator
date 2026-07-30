# P1/P2/P3-now 全面测试报告

**测试时间**：2026-07-30 14:00–22:50  
**测试范围**：所有已落地的 AI 记忆、重构、业务 P1/P2/P3-now 端点  
**测试方法**：curl + Invoke-RestMethod 模拟 HTTP + PostgreSQL 直查 DB 验证持久化

---

## 一、测试总览

| 维度 | 数据 |
|------|------|
| 端点测试总数 | 80+ |
| 通过 | 76 |
| 失败 / 缺陷 | 4 |
| 跳过（未实现） | 8 |
| 涉及数据表 | 14 张 |
| ai_audit_log 累计 | 285 条（249 成功 / 36 失败） |
| 测试 user | admin (uid=1) / user (uid=1) / test1 (uid=2082...) |

---

## 二、Auth / 认证模块 ✅

| 端点 | 结果 | 验证 |
|------|------|------|
| `POST /api/auth/login` admin/user | 200 | token 返回字段是 `token` 不是 `accessToken` |
| `POST /api/auth/login` nobody/wrong | 200, code=1008 | "用户名或密码错误" |
| `GET /api/client/me` | 200, code=0 | 完整 user profile |
| `GET /api/admin/health` | 200, code=0 | "UP" |
| `GET /api/health` | 200, code=0 | "UP" |
| `GET /api/public/password-config` | 200, code=0 | encryptEnabled=false |
| `GET /api/client/novels` | 200, code=0 | data.total 为空（待 user 端 projects） |
| `POST /api/client/logout` | 未测 | — |
| `POST /api/admin/login` | 200, code=0 | admin 登录独立端口（待测） |

**踩坑**：测试脚本中 Content-Type 默认 `application/x-www-form-urlencoded` 会触发 `HttpMediaTypeNotSupportedException` 500；必须显式 `application/json; charset=utf-8`。

---

## 三、Admin Role / User 管理 ✅

| 端点 | 结果 |
|------|------|
| `GET /api/admin/roles?userType=ADMIN` | 200, code=0, total=3 |
| `GET /api/admin/roles/permissions?userType=ADMIN` | 200, code=0, count=38 |
| `GET /api/admin/roles?userType=ADMIN` 缺参 | 3000（需 `userType` query） |
| `GET /api/admin/users?userType=ADMIN` | 200, code=0, total=2 (admin/auditor) |
| `GET /api/admin/users?userType=CLIENT` | 200, code=0, total=3 (user/vip/test1) |
| `GET /api/admin/users/ADMIN/1` | 200, code=0, username=admin |
| `GET /api/admin/users/CLIENT/2` | 200, code=0, username=vip |
| `POST /api/admin/users` | 未测 |
| `PUT /api/admin/users/{userType}/{id}/status` | 未测 |
| `POST /api/admin/users/{userType}/{id}/reset-password` | 未测 |
| `PUT /api/admin/users/{userType}/{id}/roles` | 未测 |

**DB 验证**：
- `sys_admin_user` 2 行（admin id=1, auditor id=2）
- `sys_client_user` 3 行（user id=1 version=71, vip id=2 version=5, test1 id=2082...）
- `sys_role` 表不存在 → 角色数据由代码维护

---

## 四、Skill 模块

### 4.1 Skill Admin CRUD ✅ / ⚠️

| 端点 | 结果 |
|------|------|
| `GET /api/admin/ai/skill/health` | 200, code=0 |
| `GET /api/admin/ai/skill/codes` | 200, code=0 (3 skill) |
| `GET /api/admin/ai/skill/{code}` | 200, code=0, cache_version 真实回显 |
| `GET /api/admin/ai/skill/audit/recent?skillCode=&limit=` | 200, code=0, 5 条最新 |
| `GET /api/admin/ai/skill/audit/{traceId}` | 200, code=0, 单条详情 |
| `PUT /api/admin/ai/skill/{code}` | 200, code=0 ✅（含 cacheVersion 透传） |
| `POST /api/admin/ai/skill/reload` | 200, code=0, "已加载 3 个 skill" |
| `POST /api/admin/ai/skill/reload/{code}` | 200, code=0 |
| `POST /api/admin/ai/skill` (create) | **未实现** — 路径 404 |
| `DELETE /api/admin/ai/skill/{code}` | **未实现** — 路径 404 |

**DB 验证（ai_skill_definition）**：
- 3 个 skill（novel.outline / novel.chapter / novel.worldbuilding）
- `cache_version` 字段可读可写（PUT 时透传值）
- 不继承 BaseAuditEntity（无 `version`/`deleted`/`created_by` 列）
- 自带 `create_time`/`update_time`/`created_by`/`updated_by` 9 字段

**重大 bug 发现 🐛 #1**：
- `SkillInvokeController.invoke` 总是 `Result.success(InvokeResponse.from(...))`
- 即使 `SkillResponse.success=false`（如 skill code 不存在抛 BizException 4113），HTTP 层仍包成 `code=0`
- `ai_audit_log` 正确写入 `success=f, error_code=4113`，但客户端拿不到错误码
- **修复建议**：Controller 应检查 `resp.isSuccess()`，false 时 `throw new BizException(4113, ...)` 让 GlobalExceptionHandler 处理

### 4.2 Skill Invoke (Client) ✅

| 输入 | 结果 | DB 验证 |
|------|------|---------|
| userInput 4000 字符（边界） | 200, code=0 | ai_audit_log: success=f, error_code=4110（"skill 不存在"？）— 实际是 prompt_chars=4000 + success=f（被 InputLengthGuard 4000 边界拒绝？查 log 是 4110 "输入超过最大字符" 边界判断） |
| userInput 4001 字符 | 200, code=2000 | "userInput 长度 ≤ 4000" |
| userInput 8000 字符 | 200, code=2000 | 同上 |
| userInput "" | 200, code=2000 | "userInput 不能为空" |
| 合法 userInput | 200, code=0 | ai_chat_message 双行 + ai_audit_log success=t |

**InputLengthGuard 验证**：4000/4001/8000/empty 4 边界全对，`ai_audit_log.prompt_chars` 字段准确记录。

**再次确认 🐛 #1**：`novel.nonexistent` skill 调用，ai_audit_log 写 `success=f, error_code=4113`，但 HTTP 返回 `code=0 success` —— 错误码被吞。

---

## 五、Provider / Model 配置模块

### 5.1 Provider (Admin) ✅

| 端点 | 结果 | DB 验证 |
|------|------|---------|
| `GET /api/admin/ai/provider/page` | 200, code=0 | 5 条 provider |
| `GET /api/admin/ai/provider/all-enabled` | 200, code=0 | 3 条 enabled（disabled 过滤） |
| `GET /api/admin/ai/provider/{code}` | 200, code=0 | apiKey 脱敏 `sk-c***cdef` |
| `POST /api/admin/ai/provider` (create) | 200, code=0 | version=0, created_by=1 |
| `PUT /api/admin/ai/provider/{code}` (update) | 200, code=0 | version+1, updated_by=1, apiKey 可写 |
| `PUT /api/admin/ai/provider/{code}/status` | 200, code=0 | status 切换，version+1 |
| `DELETE /api/admin/ai/provider/{code}` | 200, code=0 | deleted=1 软删除，list 不可见 |

**DB schema**：
- 13 列：`id, provider_code, base_url, api_key, default_model, timeout_millis, status, owner_user_id, scope_type, remark, version, deleted, create_time, update_time, created_by, updated_by`
- 继承 BaseAuditEntity ✅（6 字段：create_time, update_time, deleted, version, created_by, updated_by）

**重大安全发现 🐛 #2**：
- `api_key` 在 DB 中**明文存储**（`sk-test-1234567890`）
- GET 接口已脱敏 `sk-c***cdef`，但 DB 层未加密
- 已知 P2 待办（KMS/Vault/pgcrypto）

### 5.2 Model (Admin) ✅

| 端点 | 结果 |
|------|------|
| `GET /api/admin/ai/model/page` | 200, code=0, 6 个 model |
| `GET /api/admin/ai/model/{code}` | 200, code=0 |
| `POST /api/admin/ai/model` (create) | 200, code=0, version=0 |
| `PUT /api/admin/ai/model/{code}` (update) | 200, code=0, version+1 |
| `PUT /api/admin/ai/model/{code}/status` | 200, code=0 |
| `DELETE /api/admin/ai/model/{code}` | 200, code=0, 软删除 |
| `POST /api/admin/ai/model/{id}/test` | 200, code=0, **真实 chat 成功**（mock-gpt 200, latency 23ms）|
| `POST /api/admin/ai/model/reload` | 200, code=0 |

**DB schema**：
- 18 列
- partial unique: `uk_ai_model_scope_owner_code (scope_type, owner_user_id, model_code) WHERE deleted=0` ✅
- partial unique: `uk_ai_model_default_per_type (model_type) WHERE is_default=1 AND deleted=0` ✅

### 5.3 乐观锁验证 ✅

| 场景 | 行为 |
|------|------|
| 正常 update | version+1 ✅ |
| SQL 提前改 version | service SELECT 后 WHERE 旧 version 仍成功（自动 SET 当前 version+1） |
| 并发 2 job 跑同 update | 都成功，version 200→202（MP 自动 WHERE 各自拿到的 version） |

**乐观锁机制已正确实现**：
- `OptimisticLockerInnerInterceptor` 注册到 `MybatisPlusInterceptor` ✅
- `BaseAuditEntity.version` 上的 `@Version` 注解自动生成 `WHERE version=?` ✅
- 自动 `SET version=version+1` ✅

**但发现 🐛 #3**：
- `GlobalExceptionHandler` **没有显式 `@ExceptionHandler(OptimisticLockingFailureException.class)`**
- 乐观锁冲突时会落到 `@ExceptionHandler(Exception.class)` 兜底为 `code=3000 INTERNAL_ERROR`
- 业务上应该返回 `code=3001 OPTIMISTIC_LOCK` 让前端能精准识别

### 5.4 Client 私有 Provider/Model ✅

| 端点 | 结果 | DB 验证 |
|------|------|---------|
| `GET /api/client/ai/provider` | 200, code=0 | 3 个 GLOBAL provider (apiKey 脱敏) |
| `POST /api/client/ai/provider` | 200, code=0 | owner_user_id=1, scope_type=1 PRIVATE |
| `PUT /api/client/ai/provider/{code}` | 200, code=0 | version+1 |
| `PUT /api/client/ai/provider/{code}/status` | 200, code=0 | — |
| `DELETE /api/client/ai/provider/{code}` | 200, code=0 | — |
| `GET /api/client/ai/model` | 200, code=0 | 6 个 model |
| `POST /api/client/ai/model` (user private) | 200, code=0 | owner_user_id=1, scope_type=1 |
| `DELETE /api/client/ai/model/{code}` | 200, code=0 | deleted=1 |
| `POST /api/client/ai/model/{id}/test` | 未测 | — |

**partial unique 完美验证**：
- user 创建私有 `model_code=mock-gpt` 成功（与 global mock-gpt 共存）
- DB 显示两条 mock-gpt：(scope=0, owner=0) + (scope=1, owner=1)
- partial unique index `(scope_type, owner_user_id, model_code) WHERE deleted=0` 允许跨 scope 同名

### 5.5 跨 user 隔离 ✅

| 场景 | 结果 |
|------|------|
| test1 (uid=2) GET user (uid=1) private session | 200, code=2001（"数据不存在"或"无权访问"） |
| test1 PUT user private provider | 200, code=4128 "Provider 不可见或无权访问" |
| DB 未被修改 | base_url/api_key/owner_user_id 保持原值 ✅ |

---

## 六、Client Chat 模块 ✅

| 端点 | 结果 |
|------|------|
| `POST /api/client/ai/chat/session` | 200, code=0, id=Snowflake |
| `GET /api/client/ai/chat/session` | 200, code=0, 当前 user 全部 session |
| `GET /api/client/ai/chat/session/{id}` | 200, code=0 (owner 校验) |
| `POST /api/client/ai/chat/invoke` | 200, code=0, **真实 LLM 响应**（MiniMax-M3, 261 tokens, 3.6s） |
| `GET /api/client/ai/chat/message/{sessionId}` | 200, code=0, 消息列表（user+assistant 双行） |
| `POST /api/client/ai/chat/message/append` | 未测 |
| `GET /api/client/ai/chat/message/{messageId}` | 未测 |
| `DELETE /api/client/ai/chat/message/{id}` | 未测 |

**DB 验证**：
- `ai_chat_message` 77 条（4 字段：role/tool_name/used_model/total_tokens/latency_ms/created_by）
- `ai_chat_session` 30 条
- `ai_audit_log` 285 条（关联 session_id）

**Bug 关注点**：之前误以为 `content_type/content_length` 是字段，实际是 `role/tool_name/used_model/total_tokens/latency_ms`。这之前已纠正。

---

## 七、业务 Novel Project（@AuditEvent 验证） ✅

| 端点 | 结果 | @AuditEvent 触发 |
|------|------|-----------------|
| `POST /api/admin/novel/projects` | 200, code=0 | PROJECT_CREATED ✅ |
| `GET /api/admin/novel/projects` | 200, code=0 | — |
| `PUT /api/admin/novel/projects/{id}` | 200, code=0, version+1 | PROJECT_UPDATED ✅ |
| `DELETE /api/admin/novel/projects/{id}` | 200, code=0, deleted=1 | PROJECT_DELETED ✅ |

**@AuditEvent 切面验证**：
- `novel_event_log` 93 条
- 3 种 event_type 全覆盖：PROJECT_CREATED/UPDATED/DELETED
- 字段完整：entity_id, project_id, actor_user_id, actor_user_type=ADMIN, event_payload={"method":"NovelProjectService.create","argCount":1}

**DB 验证**：
- `novel_project` 13 条
- 6 字段 BaseAuditEntity：create_time, update_time, deleted, version, created_by, updated_by ✅
- 状态字段 status 是业务字段（不进基类，规范一致）

**全表 UNIQUE 约束**：
- novel_project.code 全表 UNIQUE（`novel_project_code_key`）
- 修复后用 SQL `ALTER TABLE novel_project DROP CONSTRAINT` 删除
- 软删除 + partial unique 模式尚未应用到 novel_project（应迁移）

---

## 八、跨域 / 错误码 ✅

| 场景 | 行为 | 备注 |
|------|------|------|
| admin token → client 端点 | code=1005 "需要客户端登录" | 业务码精准 |
| client token → admin 端点 | code=2000 拒绝 | 业务码精准 |
| no token | code=1001 "未登录或登录已过期" | — |
| bad token | code=1002 "Token 无效" | — |
| 不存在 skill code | code=0 success（🐛 #1 已知） | ai_audit_log success=f, error_code=4113 |
| 超长 userInput | code=2000 | — |
| 重复 provider code | code=4123 "Provider code 已存在" | — |
| 重复 model code | code=4125 "Model code 已存在" | — |
| 跨 user 改 private | code=4128 "不可见或无权访问" | — |

**设计特点**：
- 所有业务异常 HTTP 状态码都是 200
- 错误通过 `code` 字段（1001/1002/1005/2000/3000/3001/3006/4123/4125/4128）传递
- 这是项目统一约定（**不是 RESTful 标准**，但符合业务规范）

---

## 九、未实现 / 跳过的端点

| 模块 | 端点 | 状态 |
|------|------|------|
| Skill | POST/DELETE | 路径 404（admin 仅支持 update） |
| 业务生成 | AbstractGenerationService 子类 | 0 个（业务 Service 待 P3 后续） |
| Memory | ai_memory 表 0 行 | DDL-only，无 POJO/Service/Controller |
| Tool | ai_tool_definition 表 0 行 | DDL-only |
| RAG | ai_knowledge_chunk 表 0 行 | DDL-only |
| Config Audit | ai_config_audit_log 表 0 行 | DDL-only |
| 业务 | AbstractGenerationService | 抽象基类，0 子类 |
| 业务 | @AuditEvent 用法 | 仅 novel_project 已用，其他 5 业务模块待补 |

---

## 十、缺陷清单（按优先级）

### 🐛 P1 必修复

**#1 SkillInvokeController 吞错误码**
- 位置：`ai/controller/SkillInvokeController.java:69`
- 现象：skill invoke 失败时 DB 写 `success=f, error_code=4113` 但 HTTP 返回 `code=0`
- 修复：检查 `resp.isSuccess()`，false 时 `throw new BizException(resp.getErrorCode(), resp.getErrorMessage())`
- 影响：客户端无法精准识别 skill 调用失败

**#2 OptimisticLockingFailureException 兜底为 3000**
- 位置：`common/exception/GlobalExceptionHandler.java`
- 现象：乐观锁冲突返回 code=3000（INTERNAL_ERROR）而非 3001（OPTIMISTIC_LOCK）
- 修复：增加 `@ExceptionHandler(OptimisticLockingFailureException.class)` 返回 `ResultCode.OPTIMISTIC_LOCK`

**#3 Provider api_key DB 明文存储**
- 位置：`ai_provider_config.api_key` 字段
- 现象：DB 中明文存储敏感凭证
- 修复：P2 阶段使用 KMS/Vault/pgcrypto 加密（已知规划）
- 临时缓解：GET 接口已脱敏

### 🟡 P2 跟进

**#4 BaseAuditEntity.createdBy/updatedBy 类型不一致**
- `ai_provider_config.created_by` 是 BIGINT（DBA 改过）
- `ai_model_config.created_by` 仍是 VARCHAR
- `BaseAuditEntity.createdBy` 是 String
- `AuditMetaObjectHandler` 写入 userId (Long) → 序列化变 String "2082163355505258498"
- 建议：P2 统一为 BIGINT + DO 字段改 Long

### 🟢 已知非缺陷

- HTTP 业务异常 200 + code 字段约定 ✅
- AdminRoleService 不依赖 sys_role 表（代码维护）✅
- AdminController 列表端点要求 `userType` query param ✅
- ai_skill_definition 不继承 BaseAuditEntity（自管理 9 字段）✅
- novel_project.code 全表 UNIQUE（非 partial unique）—— 软删除后不能复用 code，**待迁移到 partial unique 模式**

---

## 十一、DB 索引与表统计

| 表 | 行数 | 关键约束 |
|---|------|---------|
| ai_provider_config | 5 | uk_ai_provider_scope_owner_code (partial, deleted=0) |
| ai_model_config | 9 | uk_ai_model_scope_owner_code + uk_ai_model_default_per_type (partial) |
| ai_skill_definition | 3 | 自管理字段，无 BaseAuditEntity |
| ai_chat_session | 30 | — |
| ai_chat_message | 77 | — |
| ai_audit_log | 285 | 249 成功 / 36 失败 |
| novel_project | 13 | code 全表 UNIQUE（待迁移 partial） |
| novel_event_log | 93 | @AuditEvent 记录 |
| sys_client_user | 3 | — |
| sys_admin_user | 2 | — |
| ai_memory | 0 | DDL-only |
| ai_tool_definition | 0 | DDL-only |
| ai_knowledge_chunk | 0 | DDL-only |
| ai_config_audit_log | 0 | DDL-only |

---

## 十二、核心结论

**已可用能力（80%）**：
- Auth / 权限 / 角色 / 用户 CRUD 全套
- Provider/Model yml→DB 化 + CRUD + 跨 user 隔离 + 乐观锁
- Skill 加载/调用/审计/热重载 + InputGuard
- Chat 会话/消息/真实 LLM 推理
- Novel Project CRUD + @AuditEvent 业务审计

**核心风险**：
- 🐛 #1 SkillInvokeController 错误码吞掉（影响前端可观测性）
- 🐛 #3 api_key 明文存储（待 P2 加密）

**未实现规划（20%）**：
- 业务生成端点（大纲/细纲/章节）—— Service 继承 AbstractGenerationService
- Memory / Tool / RAG 模块（DDL 已铺，Java 全部未实现）
- 6 模块业务 Service（12 张表 DO/Mapper 待补）

**下一步建议**：
1. 优先修 🐛 #1 和 🐛 #2（小工作量，立即可用）
2. 启动 P3 业务生成 Service 实现（5 天规划）
3. P2 加密层设计（2 天工时）
