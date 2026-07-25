# Lisay Govel Generator

一个 **轻量级认证框架** 演示项目：

- 后端基于 Spring Boot 3.4 + MyBatis-Plus 3.5 + JWT + RSA + BCrypt
- 前端基于 Vue 3 + TypeScript + Vite + Element Plus
- **admin / client 双端用户、角色、权限物理隔离**（互不影响）
- 包含三大件：**登录状态 / 网关 / 数据隔离**

> 当前版本**不含**小说业务模块。admin 端可对两端用户和角色做完整 CRUD；client 端为演示占位。
> 小说业务（生成 / 章节 / 审核）计划后续接入。

---

## 📑 目录

- [技术栈](#技术栈)
- [目录结构](#目录结构)
- [快速开始](#快速开始)
- [数据库初始化](#数据库初始化)
- [测试账号](#测试账号)
- [三大件架构](#三大件架构)
- [API 一览](#api-一览)
- [RSA 加密开关](#rsa-加密开关)
- [已知坑](#已知坑)

---

## 技术栈

### 后端
| 类别 | 选型 |
|------|------|
| 框架 | Spring Boot 3.4.1 |
| 语言 | Java 17 |
| 持久层 | MyBatis-Plus 3.5.9 |
| 数据库 | PostgreSQL 14+（schema 在 `init.sql`，可平滑迁移到 MySQL） |
| 缓存 | Redis（refresh token / session） |
| 鉴权 | JWT (jjwt 0.12.6) + BCrypt + RSA |
| 工具 | Lombok / Hutool / Spring AOP |

### 前端
| 类别 | 选型 |
|------|------|
| 框架 | Vue 3.5 + Composition API |
| 语言 | TypeScript |
| 构建 | Vite 8 |
| UI | Element Plus（按需自动引入） |
| 路由 | Vue Router 4.2.5 |
| HTTP | Axios + jsencrypt |

---

## 目录结构

```
lisay-govel-generator/
├── pom.xml                       # Maven 配置（Spring Boot 父工程）
├── src/
│   ├── main/
│   │   ├── java/com/zzdzz/
│   │   │   ├── NovelGeneratorApplication.java
│   │   │   ├── common/           # 通用：JWT / RSA / Result / 异常 / 上下文 / 注解
│   │   │   ├── config/           # WebMvc / 拦截器注册
│   │   │   ├── auth/
│   │   │   │   ├── common/       # 登录请求 / 分页响应
│   │   │   │   ├── shared/       # sys_refresh_token（两端共用，加 user_type 字段）
│   │   │   │   ├── admin/        # Admin 侧：entity / mapper / service / controller / dto
│   │   │   │   ├── client/       # Client 侧：同上（完全镜像）
│   │   │   │   ├── aspect/       # @PermissionAspect / @DataScopeAspect
│   │   │   │   └── interceptor/  # AuthInterceptor（按 URL 前缀 dispatch）
│   │   │   └── ai/               # AI 框架（P1 新增 - 见 docs/plans/2026-07-22-ai-framework-*.md）
│   │   │       ├── common/       # AI 常量 / 工具
│   │   │       ├── controller/   # SkillInvokeController / SkillAdminController
│   │   │       ├── llm/
│   │   │       │   ├── client/   # RemoteLlmClient（LlmHttpProperties 绑定）
│   │   │       │   ├── model/    # Message / ToolCall / LlmChatResult
│   │   │       │   └── router/   # ModelRouter / ModelConfig / ProviderConfig
│   │   │       ├── persistence/  # AiSkillDefinition / AuditLog（实体 + Mapper + Service）
│   │   │       ├── security/     # InputLengthGuard（输入长度校验）
│   │   │       └── skill/
│   │   │           ├── context/  # ContextBuilder / TemplateRenderer / TokenEstimator
│   │   │           ├── engine/   # SkillEngine（9 状态机）/ SkillContext / SkillExecutionException
│   │   │           ├── model/    # SkillDefinition / SkillRequest / SkillResponse / SkillState
│   │   │           └── registry/ # SkillRegistry / SkillRegistryInitializer
│   │   └── resources/
│   │       ├── application.yml
│   │       └── db/init.sql       # 建表 + 种子数据（幂等可重跑）
│   └── test/
├── generator-admin-ui/           # Admin 后台前端（端口 5174）
└── generator-client-ui/          # Client 用户端前端（端口 5173）
```

### 数据库表（共 11 张，物理隔离）

| Admin 侧 | Client 侧 | 共用 |
|----------|-----------|------|
| sys_admin_user | sys_client_user | **sys_refresh_token**（带 user_type 列）|
| sys_admin_role | sys_client_role | |
| sys_admin_user_role | sys_client_user_role | |
| sys_admin_permission | sys_client_permission | |
| sys_admin_role_permission | sys_client_role_permission | |

Admin 端可以**对两边**的用户和角色做 CRUD；业务表里完全没有跨端引用。

---

## 快速开始

### 0. 环境要求
- JDK 17+
- Maven 3.8+
- PostgreSQL 14+
- Redis 6+
- Node.js 18+ & npm

### 1. 初始化数据库

```bash
psql -U postgres -d novel_generator -f src/main/resources/db/init.sql
```

`init.sql` 包含 11 张表 + 5 个角色 + 15 条权限码 + 3 个示例用户，**幂等可重跑**。

### 2. 配置 application-local.yml

**敏感信息（数据库密码、JWT 密钥、RSA 私钥）一律不写入 `application.yml`，请通过 `application-local.yml` 注入。**

```bash
# 1. 复制模板
cp src/main/resources/application-local.yml.example \
   src/main/resources/application-local.yml

# 2. 编辑 application-local.yml，把 < ... > 占位符替换成真实值
#    文件已在 .gitignore 拦截，不会入库
```

`application-local.yml` 示例（多行 PEM 用 `|` 块填入）：

```yaml
spring:
  datasource:
    password: 你的本地密码
  data:
    redis:
      password: 你的Redis密码

jwt:
  secret: 你的Base64密钥    # openssl rand -base64 64

password:
  encrypt:
    enabled: false           # true=启用 RSA；false=明文
    private-key: |
      -----BEGIN PRIVATE KEY-----
      ...
      -----END PRIVATE KEY-----
    public-key: |
      -----BEGIN PUBLIC KEY-----
      ...
      -----END PUBLIC KEY-----
```

**生产环境**建议用环境变量直接覆盖（`application.yml` 已用 `${ENV_VAR:}` 占位）：

```bash
export DB_PASSWORD=xxx
export REDIS_PASSWORD=xxx
export JWT_SECRET=$(openssl rand -base64 64)
export RSA_ENABLED=true
export RSA_PRIVATE_KEY="$(cat private.pem)"   # 注意 PEM 多行
export RSA_PUBLIC_KEY="$(cat public.pem)"
```

> 📖 优先级：`application-local.yml` > 环境变量 > `application.yml` 默认值。
> 多行 PEM 用环境变量麻烦，RSA 密钥推荐走 `application-local.yml`。

### 3. 启动后端

```bash
mvn spring-boot:run
# 默认 http://localhost:8080
```

### 4. 启动前端（两个独立终端）

```bash
# 终端 1：管理后台
cd generator-admin-ui
npm install
npm run dev
# → http://localhost:5174

# 终端 2：用户端
cd generator-client-ui
npm install
npm run dev
# → http://localhost:5173
```

### 5. 登录

打开 http://localhost:5174，用 `admin / 123456` 登录管理后台。

---

## 测试账号

| 端 | 用户名 | 密码 | 角色 |
|----|--------|------|------|
| admin | `admin` | `123456` | SUPER_ADMIN（全部权限）|
| admin | `auditor` | `123456` | AUDITOR（仅内容审核）|
| client | `user` | `123456` | USER |
| client | `vip` | `123456` | VIP |

> ⚠️ 数据库里的密码是**明文 `123456`**，与 RSA 开关 `false` 配套。
> 如果你要切到 `encrypt=true`，需要先用 BCrypt 工具重新哈希所有密码（详见 [RSA 加密开关](#rsa-加密开关)）。

---

## 三大件架构

### 1️⃣ 登录状态（JWT + Refresh Token）

```
客户端 → POST /api/auth/login
       ↓
   AdminAuthService / ClientAuthService
       ↓
   JwtUtil.generateAccessToken(userId, username, roles, userType)
   SharedRefreshTokenService.create(userId, userType, token)
       ↓
   { token, refreshToken, userType, roles, ... }
```

- Access Token 30 分钟（jjwt 签名）
- Refresh Token 7 天（数据库存哈希，支持撤销）
- JWT claims：`userId / username / roles / userType`
- 续签：`POST /api/auth/refresh` + `Authorization: Bearer <refresh>`

### 2️⃣ 网关（AuthInterceptor 按 URL 前缀 dispatch）

```java
// 命中 /api/admin/**  → userType 必须 = ADMIN
// 命中 /api/client/** → userType 必须 = CLIENT
// 跨端调用 → 403
```

白名单（无需登录）：
- `/api/health`
- `/api/auth/login`、`/api/auth/refresh`
- `/api/admin/login`、`/api/admin/health`
- `/api/public/password-config`

### 3️⃣ 数据隔离（DataScopeAspect 按 userType 自动判断）

```java
@Around("@annotation(dataScope)")
public Object around(ProceedingJoinPoint pjp, DataScope dataScope) {
    if (dataScope.skip()) return pjp.proceed();              // 显式跳过
    if (UserContext.isAdmin()) return pjp.proceed();         // admin 全局可见
    DataScopeContext.set("user_id = " + UserContext.getUserId());  // client 自动加 user_id 过滤
    return pjp.proceed();
}
```

业务侧只需在 Mapper 方法上加 `@DataScope`，admin 跳过、client 自动注入 `user_id = ?`。

---

## API 一览

### 公开接口（无需登录）

| 方法 | 路径 | 用途 |
|------|------|------|
| GET | `/api/public/password-config` | 拿 RSA 开关 + 公钥 |
| GET | `/api/health` | 后端健康检查 |

### Client 端（`/api/auth/**` + `/api/client/**`）

| 方法 | 路径 | 用途 |
|------|------|------|
| POST | `/api/auth/login` | Client 用户登录 |
| POST | `/api/auth/refresh` | 续签 Access Token |
| POST | `/api/auth/logout` | 登出（撤销 refresh token）|
| GET | `/api/client/me` | 当前用户信息 |
| GET | `/api/client/users/{id}` | 读自己 / 读他人（取决于权限）|

### Admin 端（`/api/admin/login` + `/api/admin/**`）

#### 用户管理（可管理**两端**用户）

| 方法 | 路径 | 权限码 |
|------|------|--------|
| GET | `/api/admin/users?userType=ADMIN/CLIENT` | admin:user:list |
| GET | `/api/admin/users/{userType}/{id}` | admin:user:list |
| POST | `/api/admin/users` | admin:user:create |
| PUT | `/api/admin/users/{userType}/{id}` | admin:user:update |
| PUT | `/api/admin/users/{userType}/{id}/status` | admin:user:update |
| POST | `/api/admin/users/{userType}/{id}/reset-password` | admin:user:reset-password |
| DELETE | `/api/admin/users/{userType}/{id}` | admin:user:delete |
| PUT | `/api/admin/users/{userType}/{id}/roles` | admin:user:assign-role |

#### 角色管理（可管理**两端**角色）

| 方法 | 路径 | 权限码 |
|------|------|--------|
| GET | `/api/admin/roles?userType=ADMIN/CLIENT` | admin:role:list |
| GET | `/api/admin/roles/{userType}/{id}` | admin:role:list |
| GET | `/api/admin/roles/permissions?userType=...` | admin:role:list |
| POST | `/api/admin/roles` | admin:role:create |
| PUT | `/api/admin/roles/{userType}/{id}` | admin:role:update |
| DELETE | `/api/admin/roles/{userType}/{id}` | admin:role:delete |
| PUT | `/api/admin/roles/{userType}/{id}/permissions` | admin:role:assign-permission |

---

## RSA 加密开关

```yaml
password:
  encrypt:
    enabled: false    # ← 改这里
```

| 模式 | 登录 / 注册 / 重置密码 时 |
|------|---------------------------|
| `false`（默认）| 前后端都走明文。开发期推荐。 |
| `true` | 前端拿公钥 `encryptPassword()` → 后端 `passwordUtil.decryptInput()` 解密 → BCrypt 校验入库 |

### 切换到 `enabled=true` 的步骤

1. 生成密钥对（首次启动时自动生成到 `classpath:rsa/public.pem` / `private.pem`）
2. 把 `init.sql` 里的所有 `'123456'` 替换为 BCrypt 哈希（用 `PasswordUtil.hash()` 生成）
3. 把 `application.yml` 改为 `enabled: true`
4. 重启后端 + 清空前端 localStorage

> ⚠️ 切到 true 后，**DB 里旧明文密码无法登录**——必须先 hash 一遍。

---

## 已知坑

### ⚠️ Vue Router 必须 ≤ 4.2.5

**症状**：Edge 浏览器点击最小化后立刻弹回顶层。

**原因**：Vue Router 4.3.0+ 在 `document.visibilitychange` 回调里调用 `history.replaceState()` 保存滚动位置，触发 Edge 内核 BUG（错误判定页面需激活）。

**解决**：
```bash
# 两个前端都执行
npm install vue-router@4.2.5
```

Chrome / Firefox 没事，但 Edge 用户占比大，建议锁死 4.2.5。

### ⚠️ PostgreSQL 主键不自增

所有实体用 `@TableId(type = IdType.ASSIGN_ID)`（雪花算法），**不是 `AUTO`**。

如果有人手贱改成 `AUTO`，INSERT 会因 id 为 null 报错（因为 SQL 是 `BIGINT PRIMARY KEY` 而不是 `BIGSERIAL`）。

### ⚠️ Node.js 18+ / npm 9+

Element Plus + jsencrypt 在低版本 Node 上可能有兼容问题，建议 Node 18+。

### ⚠️ RSA 私钥 / JWT 密钥安全

- 真实密钥一律通过 `application-local.yml`（**不入库**）或环境变量注入
- 仓库里的 `application.yml` 全部用 `${ENV_VAR:}` 占位符，**无任何明文密钥**
- `*.pem` / `application-local.yml` 已在根 `.gitignore` 拦截
- 提交前自查：`git status --short | grep -E 'application-local\.yml|\.pem$'` 应该是空

### ⚠️ RSA 私钥文件

`classpath:rsa/private.pem` **绝不能提交到 Git**（已在根 `.gitignore` 拦截）。生产环境请用密钥管理服务。

---

## License

仅供学习演示。