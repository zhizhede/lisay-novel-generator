# lisay-govel-generator 开发规约

> P2 及之后所有新代码必须遵循。P1 已存在代码沿用历史命名，不强制重写。

---

## 0. 最高设计宗旨

> **一句话**：开发阶段，admin 端与 client 端的权限要完全一致。

### 0.1 适用范围

- **"开发阶段"** 指：从项目立项到 V1 上线前的整个内测 / 联调 / 演示阶段。
- **"权限一致"** 指：除 §0.3 列出的 2 项例外以外，**业务权限码、菜单 / 路由可见性、数据可见范围、接口拦截逻辑**两端共用同一套——admin 能调的接口 client 也能调，反之亦然；不存在 admin-only 或 client-only 的业务接口。
- **目的**：避免在开发阶段被"两端权限不一致"反复阻塞联调、演示、问题复现；权限差异属于运营策略，不属于开发期应被前置验证的逻辑。

### 0.2 硬约束（开发阶段必须遵守）

- [ ] 业务接口按"两端都可调"设计，**禁止**出现 `@PreAuthorize("hasRole('ADMIN') and not hasRole('CLIENT')")` 这类提前收紧的限制
- [ ] 菜单 / 路由按"两端都可访问"装配；前端 Layout 的菜单数据从同一份权限码列表过滤，不分前端各写一份
- [ ] 数据可见性按"业务规则"判断（如"按 `project_id` 隔离"），**不**按"端"判断（开发阶段不区分"admin 看全部 / client 看自己"）
- [ ] 权限码表（`sys_*_permission`）两端共用一张表，**禁止**拆 `sys_admin_permission` / `sys_client_permission`
- [ ] PR 评审时，凡涉及"两端行为差异"的设计一律打回，要求改回"两端一致"

### 0.3 例外（仅限 2 项）

| # | 例外 | 原因 |
|---|---|---|
| 1 | 登录入口与 token 颁发 | admin / client 是两个不同的前台工程，各走各的登录页（`/admin/login` vs `/client/login`），session / JWT 颁发链路分两端 |
| 2 | 账号体系本身（注册、找回密码、VIP、付费） | client 是面向 C 端的账号体系，admin 是面向内部运营的账号体系，业务语义本就不同 |

> 除上述 2 项外，任何"两端权限差异"都属于违反本宗旨。

### 0.4 上线后的策略

V1 上线后，再按 admin / client 的真实业务边界拆权限码、加角色分级、做数据范围隔离（如 admin 全局可见 / client 仅看自己项目）。本规约**不**约束上线后的策略，但开发阶段任何"提前引入 admin / client 权限差异"的设计都属于违反本宗旨。

---

## 1. 数据库表规范

### 1.1 通用 4 字段（每张业务表必含）

| 字段 | 语义 | 类型 | 默认 | 约束 |
|---|---|---|---|---|
| `create_time` | 创建时间 | `TIMESTAMPTZ` | `now()` | `NOT NULL` |
| `update_time` | 更新时间 | `TIMESTAMPTZ` | `now()` | `NOT NULL`（每次 UPDATE 刷新） |
| `deleted` | 软删除 | `SMALLINT` | `0` | `NOT NULL CHECK (deleted IN (0,1))` |
| `status` | 是否启用 | `SMALLINT` | `1` | `NOT NULL CHECK (status IN (0,1))` |

> P1 历史表沿用 `created_at` / `updated_at`（语义等价），新表必须用上表命名。

### 1.2 其它硬约束

- 主键：**按业务域拆分策略**，详见 §1.3
- 时间统一 `TIMESTAMPTZ`（不带时区的时间字段一律禁止）
- 软删除：`WHERE deleted = 0`，禁止硬删业务数据
- 软唯一：部分唯一索引 `CREATE UNIQUE INDEX ... ON ... (col) WHERE deleted = 0`
- 每张表 / 核心字段必须有 `COMMENT ON TABLE` / `COMMENT ON COLUMN` 中文注释
- 表名 `snake_case` + 业务前缀（`sys_` / `ai_` / `biz_` 等），列名 `snake_case`
- `update_time` 自动刷新推荐 DB 触发器（`BEFORE UPDATE`），见 `migrate-1-统一软删除规范.sql` 参考
- **`status` 字段不进 `BaseAuditEntity` 基类**（启用/禁用 vs 激活/草稿 vs 成功/失败，跨业务表语义不一致），由子类按业务语义声明，详见 §3.4

### 1.3 PK 策略（按业务域拆分）

> **决策原因**：P2-now 阶段识别出 PK 策略冲突——ai 域 4 张表用 DB 序列（AUTO），auth 域 14 张 POJO 用雪花算法（ASSIGN_ID）。两套方案各有合理性：雪花全局唯一且跨域 JOIN 友好；AUTO 单调递增且 DB 端可观测。经 2026-07-26 grilling 决策：**按业务域归属自动套用，不强制统一**。

#### PK 类型映射表

| 业务域 | 子包 | 表前缀 | PK 类型 | Entity `@TableId` | 生成位置 |
|---|---|---|---|---|---|
| **auth 域** | `com.zzdzz.auth.admin` / `.client` | `sys_*` | `BIGINT PRIMARY KEY` | `IdType.ASSIGN_ID` | Java 端（雪花算法） |
| **ai 域** | `com.zzdzz.ai` | `ai_*` | `BIGSERIAL PRIMARY KEY` | `IdType.AUTO` | DB 端 `nextval()` |
| **审计域** | `com.zzdzz.ai`（共享） | `audit_log` | `BIGSERIAL PRIMARY KEY` | `IdType.AUTO` | DB 端 `nextval()` |

#### 适用范围

- **新增业务表**：按 `com.zzdzz.<domain>.persistence.entity.*` 包路径自动归类——`auth.*` 包下用雪花（`BIGINT` + `ASSIGN_ID`），`ai.*` 包下用 AUTO（`BIGSERIAL` + `AUTO`）
- **PR 自检**：§3.2.6 第 6 项"PK 策略一致性"必须过——Entity 的 `@TableId` 类型必须与表 DDL 的 PK 类型匹配（雪花写入 BIGINT 列无问题；AUTO 必须配 BIGSERIAL 否则序列空转）
- **跨域 FK**：雪花 ID（64-bit）可写入 BIGSERIAL 列但不消费序列；不允许 AUTO 表 id 引用雪花表 id 时出现 id 冲突（雪花全局唯一，序列单库唯一，跨域 join 不会出现重复 id）

> **P3 演进脚注**：未来 P3 重构时评审是否统一 PK 策略（统一雪花 / 统一 AUTO / 维持拆分）。本规约不绑定 P3 决策，避免"以今度古"。

---

## 2. SQL 文件规范

### 2.1 位置与命名

全部生产 SQL 集中在 `src/main/resources/db/`，命名格式：

```
<动作>-<顺序>-<业务名>.sql
```

- 动作：`init`（空库初始化）/ `migrate`（演进变更）/ `seed`（种子数据）
- 顺序：全局递增阿拉伯数字
- 业务名：中文短语，简洁描述业务

示例：`init-1-初始化后台管理.sql`、`migrate-1-统一软删除规范.sql`、`seed-1-默认管理员.sql`

### 2.2 必须遵守

- 严格 **PostgreSQL 16** 语法，可在空库直接执行
- 单文件 < 200 行 DDL/DML（防止 DBeaver batch 中断）
- DDL 全部带 `IF NOT EXISTS` / `DROP IF EXISTS`；DML 用 `ON CONFLICT (...) DO NOTHING` 幂等
- 每个文件按业务分章节 `§X-Y`，每章节起止心跳 `DO $$ BEGIN RAISE NOTICE '...'; END $$;`
- 顶部注释：业务简介、依赖文件、幂等说明
- 末尾带 1~2 段验证 `SELECT`（用 `information_schema` 或 `COUNT(*)` 核对）
- 一个文件只承载一个业务，禁止跨业务混杂
- 文件头部声明**依赖的上游文件**

### 2.3 注释风格

- 行注释统一 `--`，不用 `#`
- 表 / 字段注释：`COMMENT ON TABLE <t> IS '...';` / `COMMENT ON COLUMN <t>.<c> IS '...';`
- 注释语言：中文

---

## 3. Java 实体类命名

| 类型 | 命名 | 后缀 | 用途 |
|---|---|---|---|
| 数据库实体 | `<TableName>DO` | `DO`（Data Object，阿里规范） | DB 表 1:1 映射，仅做字段映射 |
| 前端交互 | `<TableName>VO` | `VO`（View Object） | 响应体（不可变，`@Value` + `@Builder`） |
| 前端交互 | `<TableName>FormReq` | `FormReq` | 请求体（可变，`@Data` + Bean Validation） |
| 查询层 | `<TableName>QueryDTO` | `QueryDTO` | 复杂查询条件 |
| 查询层 | `<TableName>DetailDTO` | `DetailDTO` | 多表 JOIN 详情结果 |

> **`DO` 是数据库表的唯一合法命名**——历史 Entity（裸名 / `Entity` 后缀）按 §4 P2 过渡条款处理。

### 3.1 互不替代

- DO **不能**直接做 Controller 入参 / 出参，必须 VO / FormReq
- VO / FormReq **不能**挂 `@TableName` / `@TableField` 等持久化注解
- 复杂查询（多表 JOIN / 聚合）Mapper 返回 `DetailDTO` / `QueryDTO`，不返回 DO
- 校验注解（`@NotBlank` 等）写在 FormReq，**不写在** DO
- 命名后缀是**强类型红线**：`DO` 不准出现在 Controller 层 / `api/` 包；`VO` / `FormReq` 不准出现在 `persistence/` 包

### 3.2 强制目录结构（业务域优先）

项目按**业务域**组织（不是按技术层横切），每个业务域根包名是 `com.zzdzz.<domain>`，内部按"技术关注点"再分子包。

#### 3.2.1 业务域根包名（当前 + 规划）

| 业务域 | 根包 | 职责 |
|---|---|---|
| 后台管理 | `com.zzdzz.auth.admin` | 管理员用户/角色/权限管理 |
| 用户端 | `com.zzdzz.auth.client` | 用户注册/登录/VIP |
| AI 框架 | `com.zzdzz.ai` | skill / llm / rag / knowledge / 审计 |
| 系统域（规划） | `com.zzdzz.sys` | 系统配置 / 字典 / 监控 |
| 业务域（规划） | `com.zzdzz.biz` | 业务侧编排 |

#### 3.2.2 强制子包

每个业务域根包下，**必须**按下列结构组织（按需取子集，但子包名不得自创）：

```
com.zzdzz.<domain>/
├── controller/                   # HTTP 入口：@RestController
│   └── <TableName>AdminController
├── service/                      # 业务编排：@Service
│   └── <TableName>Service
├── api/                          # 前端交互层（暴露 HTTP 出入参）
│   ├── vo/                       # 响应体：@Value + @Builder 不可变
│   │   └── <TableName>VO
│   ├── form/                     # 请求体：@Data + @Valid 可变
│   │   └── <TableName>FormReq
│   └── dto/                      # 复杂查询 / 跨表 JOIN（详见 §3.6）
│       ├── <TableName>QueryDTO
│       └── <TableName>DetailDTO
├── persistence/                  # DB 持久化层
│   ├── entity/                   # DO：extends BaseAuditEntity（详见 §3.5），类名带 DO 后缀
│   │   └── <TableName>DO
│   └── mapper/                   # MyBatis Mapper 接口
│       └── <TableName>Mapper
└── internal/                     # 业务域内部辅助（不暴露 HTTP）
    ├── vo/                       # 业务不可变值对象（与 api/vo/ 区别：不出 API）
    │   └── <Xxx>Config
    └── util/                     # 业务域专属工具类
```

#### 3.2.3 跨业务域共享代码（必须在 `common` 下）

| 类型 | 位置 |
|---|---|
| 公共 Entity 基类 | `com.zzdzz.common.persistence.entity.BaseAuditEntity`（详见 §3.5） |
| MyBatis-Plus 全局 Handler | `com.zzdzz.common.persistence.handler.AuditMetaObjectHandler`（详见 §3.5.7） |
| 通用异常 / Result | `com.zzdzz.common.exception.*` / `com.zzdzz.common.result.*`（已存在） |
| 通用注解 / 工具 | `com.zzdzz.common.annotation.*` / `com.zzdzz.common.util.*` |

> 禁止在某个业务域下放"跨域共享基类"——会形成跨模块反向依赖。

#### 3.2.4 互不替代（每个目录的红线）

| 目录 | 允许 | 禁止 |
|---|---|---|
| `controller/` | `@RestController` 类 | Service / Mapper / DO 类 |
| `service/` | `@Service` 业务编排类 | Controller 注解 / Mapper 接口 |
| `persistence/entity/` | `extends BaseAuditEntity` 的 DO（类名带 `DO` 后缀） | `@TableName` 之外的注解（VO / FormReq 不要混进） |
| `persistence/mapper/` | `extends BaseMapper<XXX>` 的 Mapper 接口 | DO 类 / `@Service` 类 |
| `api/vo/` | `@Value` + `@Builder(toBuilder=true)` 不可变响应体 | `@Data` / `@TableName` / 可变字段 |
| `api/form/` | `@Data` + `@Valid` 可变请求体 | `@TableName` 持久化注解 |
| `api/dto/` | QueryDTO / DetailDTO（详见 §3.6） | DO 直接当 DTO / 当 VO |
| `internal/vo/` | 业务不可变值对象 | 直接暴露 HTTP（必须先转 `api/vo/`） |

#### 3.2.5 历史 → 新规范的迁移矩阵

| 当前位置 | 目标位置 | 处置 |
|---|---|---|
| `com.zzdzz.auth.admin.entity.AdminUser`（裸名） | `com.zzdzz.auth.admin.persistence.entity.AdminUserDO` | **P1 沿用旧类名**，按 §4 过渡条款处理（切基类 / 业务改版 / 包迁移时同步加 DO 后缀） |
| `com.zzdzz.auth.admin.dto.UserFormReq` | `com.zzdzz.auth.admin.api.form.UserFormReq` | **P1 沿用**，P2 业务改版时迁移 |
| `com.zzdzz.auth.admin.dto.UserVO` | `com.zzdzz.auth.admin.api.vo.UserVO` | **P1 沿用**，P2 改 `@Value` 时迁移 |
| `com.zzdzz.ai.persistence.AiProviderConfig`（裸名） | `com.zzdzz.ai.persistence.entity.AiProviderConfigDO` | **P2-now 必须迁移**（类名 + 包路径 +DO 后缀，不在 P1 历史兼容范围） |
| `com.zzdzz.ai.persistence.AiProviderConfigMapper` | `com.zzdzz.ai.persistence.mapper.AiProviderConfigMapper` | **P2-now 必须迁移** |
| `com.zzdzz.ai.persistence.AiProviderConfigService` | `com.zzdzz.ai.service.AiProviderConfigService` | **P2-now 必须迁移** |
| `com.zzdzz.ai.persistence.AiSkillDefinition`（裸名） | `com.zzdzz.ai.persistence.entity.AiSkillDefinitionDO` | **P2-now 必须迁移**（切基类 + 类名 +DO 后缀） |
| `com.zzdzz.ai.persistence.AiSkillDefinitionMapper` | `com.zzdzz.ai.persistence.mapper.AiSkillDefinitionMapper` | 同上 |
| `com.zzdzz.ai.persistence.AiSkillDefinitionService` | `com.zzdzz.ai.service.AiSkillDefinitionService` | 同上 |
| `com.zzdzz.ai.llm.router.ProviderConfig`（值对象） | `com.zzdzz.ai.internal.vo.ProviderConfig` | P2 拆不可变值对象时迁移 |
| `com.zzdzz.ai.llm.router.ModelConfig`（值对象） | `com.zzdzz.ai.internal.vo.ModelConfig` | 同上 |

> P2-now 新建的 DO / Mapper / Service **必须**落在新路径——`com.zzdzz.ai.persistence` 同级扁平布局视为违规。

#### 3.2.6 PR 自检清单（reviewer 必查）

每次 PR 涉及新增 / 重命名 / 删除 DO / Mapper / Service / Controller / VO / FormReq / DTO，**必须**逐条核对：

- [ ] 新增 DO 在 `<domain>.persistence.entity/`，且 **类名带 `DO` 后缀** + `extends BaseAuditEntity`？
- [ ] 新增 Mapper 在 `<domain>.persistence.mapper/`，且 `extends BaseMapper<XXX>`？
- [ ] 新增 Service 在 `<domain>.service/`，且 `@Service` + 不持有 Mapper 之外的 DB 依赖？
- [ ] 新增 Controller 在 `<domain>.controller/`，且仅依赖 Service（不直接持有 Mapper / DO）？
- [ ] 新增 VO 在 `<domain>.api.vo/`，且 `@Value` + `@Builder(toBuilder=true)` + 无 setter？
- [ ] 新增 FormReq 在 `<domain>.api.form/`，且 `@Data` + `@Valid` 校验？
- [ ] 新增 QueryDTO / DetailDTO 在 `<domain>.api.dto/`（详见 §3.6）？
- [ ] 没有把 DO 直接当 Controller 出入参？
- [ ] 没有在 Mapper 返回值类型里出现 VO / FormReq？
- [ ] 没有在 DO 上加 `@Builder`（Builder 是 VO 不可变的工具，DO 不需要）？
- [ ] **类名后缀自检**：Controller 入参只允许 `VO` / `FormReq` / `QueryDTO` / `DetailDTO`；Controller 出参只允许 `VO` / `DetailDTO`；Mapper 返回只允许 `DO` / `DetailDTO` / `QueryDTO`
- [ ] **基类字段类型对齐**：`extends BaseAuditEntity` 的 DO，`createdBy` / `updatedBy` 必须保持 `Long`（用户 ID），**禁止**私自改为 `String`（username）丢失审计追溯，或 `Integer`（业务 ID）破坏类型一致？
- [ ] **中间表 partial unique index**：多对多关联表（如 `*_user_role` / `*_role_permission`）DDL 必须用 `CREATE UNIQUE INDEX ... ON ... (col1, col2) WHERE deleted = 0`，**禁止** `CONSTRAINT ... UNIQUE`（软删除场景会冲突导致无法重新分配同一对关联）？

**违反任一项的 PR 直接打回，不进 review 队列。**

#### 3.2.7 为什么需要 `persistence/` 这一层（设计依据）

规范决策必须有理有据，避免每次 PR 评审都重新回答。`persistence/` 这一层不是凭空加的，**5 条理由**：

| # | 理由 | 解释 |
|---|---|---|
| 1 | **命名边界 = 一眼看清职责** | `controller/` / `service/` / `api/` / `persistence/` / `internal/` 每个子包名直接表达它的关注点。如果数据库实体类直接放 `ai/entity/`，包名上看不出"这是 DB 表的 1:1 映射，还是业务对象"。 |
| 2 | **包名即红线：依赖方向单向流动** | 有了 `persistence/` 这一层，靠包名就能自查倒挂依赖（如 DO 出现在 Controller 入参、Mapper 出现在 Service 之外等）。没有这一层时，这些红线只能靠 Reviewer 人肉记忆。 |
| 3 | **未来扩展不痛苦** | 当前每域 1 个 ORM（MyBatis-Plus）。未来加 ClickHouse / Redis / Elasticsearch 时，自然展开为 `persistence/{entity, mapper, jpa, cache, es}/`。没有 `persistence/` 这一层就只能横向堆 `ai/mapper/`、`ai/jpa/`、`ai/cache/` 等混乱命名。 |
| 4 | **DO 是"反模式高频发源地"，包名要给暗示** | 数据库实体类容易被滥用：业务方法写到 DO 上、加 `@JsonProperty` 直接当 VO 用、传到 Controller 出参。`ai.persistence.entity.AiProviderConfigDO` 这种长包名明确暗示"这是底层实现细节"，业务代码看到后会本能反应"应该转 VO 再用"。 |
| 5 | **生态共识** | Spring Data 用 `repositories/` / `entities/`、JHipster 用 `repository/`、阿里 Java 开发手册强制 DAO 层单独切。虽然具体命名五花八门，但**持久化层要单独切**是行业共识。`persistence/` 这个词在 Java EE / Jakarta EE 里有官方含义（JPA 注解就在 `jakarta.persistence.*`）。 |

> **不要因为"看起来多一层"就想合并**——这个层级换来的"包名自检 + 未来扩展 + 反模式抑制"收益远大于多打 7 个字符的成本。

### 3.3 DO 通用

- 类名 **必须**带 `DO` 后缀（`AiProviderConfigDO` / `AiModelConfigDO` / `AdminUserDO` 等），文件名与类名一致（`AiProviderConfigDO.java`）
- 新表 DO 必须继承 `BaseAuditEntity`（含 4 字段，`OffsetDateTime` 类型）
- 软删除字段加 `@TableLogic`；时间字段 `@TableField(fill = FieldFill.INSERT_UPDATE)`
- 时间字段统一 `OffsetDateTime`（非 `LocalDateTime`）
- 主键 `@TableId(type = IdType.AUTO)`
- **5 个公共字段**（`create_time` / `update_time` / `deleted` / `created_by` / `updated_by`）由基类 `com.zzdzz.common.persistence.entity.BaseAuditEntity` 承载，**禁止在子类重复声明**，详见 §3.5

### 3.4 VO 通用

- 响应 VO **不可变**：`@Value` + `@Builder(toBuilder = true)`，所有字段 `private final`，无 setter
- 请求体 FormReq 用 `@Data`，由 Controller `@Valid` 校验
- 时间字段统一 `OffsetDateTime`（Jackson 自动序列化为 ISO 8601）

### 3.5 公共字段基类（`BaseAuditEntity`）

所有新表 DO **必须**继承统一基类承载 6 个公共字段，避免每个实体重复声明、`@TableLogic` 注解放落各处、审计字段命名漂移、并发修改丢失更新。

#### 3.5.1 基类位置与命名

| 项 | 值 |
|---|---|
| 全限定名 | `com.zzdzz.common.persistence.entity.BaseAuditEntity` |
| 所在模块 | `common`（跨模块共享，**不属于任何业务模块的 `persistence/` 目录**） |
| 修饰符 | `abstract class`（禁止直接 `new`） |
| 承载字段数 | **6**（详见 §3.5.2，P3-now 2026-07-26 由 5 升 6） |
| 抽象方法 | `public abstract Long getId();`（P3-now 2026-07-26 新增，供泛型基类访问主键） |

> 为什么放 `common` 而不是 `<module>/persistence/`：基类会被多个业务模块（`ai` / `sys` / `biz` …）的 DO 引用；放在某个业务模块会形成跨模块反向依赖。

#### 3.5.2 基类承载的 6 个字段（P3-now 2026-07-26 由 5 升 6）

| 字段 | Java 类型 | DB 类型 | MyBatis-Plus 注解 | 填充策略 |
|---|---|---|---|---|
| `createTime` | `OffsetDateTime` | `TIMESTAMPTZ` | `@TableField(value="create_time", fill=FieldFill.INSERT)` | `MetaObjectHandler` 插入时填 `now()`（DB 触发器兜底） |
| `updateTime` | `OffsetDateTime` | `TIMESTAMPTZ` | `@TableField(value="update_time", fill=FieldFill.INSERT_UPDATE)` | 应用层 + DB `BEFORE UPDATE` 触发器双保险（详见 §3.5.8 双写策略） |
| `deleted` | `Short` | `SMALLINT`（DEFAULT 0） | `@TableLogic` + `@TableField(value="deleted")` | MyBatis-Plus 自动处理；DB DEFAULT 0 兜底 |
| `createdBy` | `Long` | `BIGINT`（NULL 允许） | `@TableField(value="created_by", fill=FieldFill.INSERT)` | `MetaObjectHandler` 从 `UserContext.getUserId()` 取当前登录用户 ID；无登录态返回 `null` |
| `updatedBy` | `Long` | `BIGINT`（NULL 允许） | `@TableField(value="updated_by", fill=FieldFill.INSERT_UPDATE)` | 同上，每次更新覆盖 |
| `version` ⭐ | `Integer` | `INT`（DEFAULT 0） | `@Version` + `@TableField(value="version", fill=FieldFill.INSERT)` | **P3-now 新增** MP 自动乐观锁（详见 §3.5.8） |

**`status` 字段不进基类**——跨业务表语义不一致（启用/禁用、激活/草稿、成功/失败），由子类按业务语义自行声明。详见 §1.2。

#### 3.5.3 基类实现模板

```java
package com.zzdzz.common.persistence.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableLogic;
import lombok.Getter;

import java.io.Serializable;
import java.time.OffsetDateTime;

/**
 * 所有业务 Entity 的公共字段基类。
 *
 * <p>承载 5 个字段：create_time / update_time / deleted / created_by / updated_by。
 * status 字段不进基类（跨业务表语义不一致），由子类按业务需求自行声明。
 *
 * <p>字段是 {@code public final} 且无 setter 的原因：
 * <ul>
 *   <li>字段语义不可变——只能由 MyBatis-Plus / MetaObjectHandler / DB 触发器写入</li>
 *   <li>无 setter 防止业务代码绕过填充策略直接修改审计时间 / 创建人</li>
 *   <li>子类不允许重写这 5 个字段</li>
 * </ul>
 *
 * <p>P1 历史表（{@code created_at} / {@code updated_at} 命名）不继承本类，需先跑
 * {@code migrate-1-统一软删除规范.sql} 重命名后再继承。
 */
@Getter
public abstract class BaseAuditEntity implements Serializable {

    /** 创建时间（应用层 MetaObjectHandler 填，DB 触发器兜底） */
    @TableField(value = "create_time", fill = FieldFill.INSERT)
    public final OffsetDateTime createTime;

    /** 更新时间（应用层 + DB 触发器双保险） */
    @TableField(value = "update_time", fill = FieldFill.INSERT_UPDATE)
    public final OffsetDateTime updateTime;

    /** 软删除标记（0=未删 1=已删，MyBatis-Plus @TableLogic 自动处理） */
    @TableLogic
    @TableField(value = "deleted")
    public final Short deleted;

    /** 创建人用户 ID（由 AuditMetaObjectHandler 从 UserContext.getUserId() 提取；无登录态为 null） */
    @TableField(value = "created_by", fill = FieldFill.INSERT)
    public final Long createdBy;

    /** 更新人用户 ID（每次更新覆盖） */
    @TableField(value = "updated_by", fill = FieldFill.INSERT_UPDATE)
    public final Long updatedBy;

    /** 无参构造（MyBatis-Plus 反射实例化必用）+ protected 防外部直接 new */
    protected BaseAuditEntity() {
        this.createTime = null;
        this.updateTime = null;
        this.deleted    = 0;     // 默认未删除
        this.createdBy  = null;
        this.updatedBy  = null;
    }
}
```

#### 3.5.4 子类必须遵守的硬约束

- **必须**在子类声明 `@TableName("具体表名")`，基类**不**声明
- **必须**保留基类的 5 个字段原样（`public final`，子类不能 shadow / override）
- **禁止**在子类重新声明同名字段（`createTime` / `updateTime` / `deleted` / `createdBy` / `updatedBy`）
- **禁止**给 5 个字段加 setter（基类已无 setter，子类不能加 `@Setter` / `@Data`）
- **推荐**子类仅加 `@Getter`（仅对自己的业务字段生成 getter），或 `@Data`（只对自己的字段生成 getter / setter——前提是 5 个基类字段已经 `final` 无 setter）
- 子类额外声明的业务字段必须自己加 `@TableField` 注解（`@TableField` 只覆盖字段名映射，不影响基类的填充策略）

#### 3.5.5 子类使用模板

```java
package com.zzdzz.ai.persistence;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.zzdzz.common.persistence.entity.BaseAuditEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * AI Provider 配置实体（对应 ai_provider_config 表）。
 *
 * <p>P2-now：DB 是唯一 source of truth；{@code yml.ai.providers} 已废弃。
 *
 * <p>5 个公共字段（createTime / updateTime / deleted / createdBy / updatedBy）
 * 由 {@link BaseAuditEntity} 承载，本类不重复声明。
 *
 * <p>类名带 {@code DO} 后缀（Data Object，阿里 Java 开发手册规范）。
 */
@Getter
@Setter
@TableName("ai_provider_config")
public class AiProviderConfigDO extends BaseAuditEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String providerCode;
    private String baseUrl;
    private String apiKey;
    private String defaultModel;
    private Integer timeoutMillis;

    /** status 字段不进基类，子类按业务声明（语义：1=启用 0=禁用） */
    private Short status;

    private String remark;
}
```

#### 3.5.6 历史 POJO 迁移路径（P1 → P2）

P1 已存在的 POJO（无基类）**必须**按以下顺序迁移：

1. 跑 `migrate-1-统一软删除规范.sql` 把 `created_at` / `updated_at` 重命名为 `create_time` / `update_time`
2. 删除 POJO 中的 5 个字段声明（`createTime` / `updateTime` / `deleted` / `createdBy` / `updatedBy`）
3. **把类名加 `DO` 后缀**（如 `AdminUser` → `AdminUserDO`）
4. 把 POJO 改成 `extends BaseAuditEntity`
5. 删除 POJO 上残留的 `@TableLogic`（已在基类）
6. 注册 `AuditMetaObjectHandler` Bean（详见 §3.5.7）
7. 单元测试验证 insert / update / soft-delete 行为一致

#### 3.5.7 `MetaObjectHandler` 配套（必须与基类同时上线）

基类用 `FieldFill.INSERT` / `FieldFill.INSERT_UPDATE` 自动填充，必须配一个全局 Handler：

```java
package com.zzdzz.common.persistence.handler;

import com.baomidou.mybatisplus.core.handlers.MetaObjectHandler;
import com.zzdzz.common.context.UserContext;
import org.apache.ibatis.reflection.MetaObject;
import org.springframework.stereotype.Component;

import java.time.OffsetDateTime;

@Component
public class AuditMetaObjectHandler implements MetaObjectHandler {

    @Override
    public void insertFill(MetaObject metaObject) {
        OffsetDateTime now = OffsetDateTime.now();
        Long userId = currentUserId();
        strictInsertFill(metaObject, "createTime", OffsetDateTime.class, now);
        strictInsertFill(metaObject, "updateTime", OffsetDateTime.class, now);
        strictInsertFill(metaObject, "createdBy",  Long.class,           userId);
        strictInsertFill(metaObject, "updatedBy",  Long.class,           userId);
    }

    @Override
    public void updateFill(MetaObject metaObject) {
        strictUpdateFill(metaObject, "updateTime", OffsetDateTime.class, OffsetDateTime.now());
        strictUpdateFill(metaObject, "updatedBy",  Long.class,           currentUserId());
    }

    /** 从 UserContext 取当前登录用户 ID；无登录态返回 null（DB 列允许 NULL） */
    private Long currentUserId() {
        return UserContext.getUserId();
    }
}
```

#### 3.5.8 P1 vs P2 兼容矩阵

| 情况 | 处理 |
|---|---|
| P1 表（`created_at` / `updated_at` 命名） | 先跑 `migrate-1-统一软删除规范.sql` 重命名，再继承基类 |
| P1 表已有自己的 `deleted` 字段 | 删本地 `deleted`（基类接管）；保留本地 `status`（不进基类） |
| P1 表已有自己的 `created_by` / `updated_by` | 删本地字段（基类接管） |
| 同一 DB 有 P1 + P2 两套表 | P2 新表继承基类；P1 旧表沿用本地字段直到迁移完成 |

> 历史 POJO 不能"一夜切完"——基类硬约束只对 P2 起新增 / 重写场景生效，P1 历史 POJO 按 §4 的"沿用历史命名 + 过渡条款"原则逐步迁移（切基类 / 业务改版 / 包迁移时同步加 `DO` 后缀）。

#### 3.5.9 中间表（多对多关联表）exception 条款

多对多关联表（如 `sys_admin_user_role` / `sys_admin_role_permission` / `sys_client_user_role` / `sys_client_role_permission`）有以下**4 条**额外硬约束，是 §3.5 一般 DO 规则的例外说明。

**1. 必须继承 `BaseAuditEntity`**

业务"取消关联"= 软删除（`deleted=1`），**不走物理 DELETE**。理由：

- 数据不可物理删除是项目级原则（详见 §1.2）
- 物理 DELETE 会丢失审计痕迹（谁在何时取消了用户 X 的角色 Y，无法回答"为什么这个用户现在没这个权限"）

**2. DDL 必须用 partial unique index，禁止 `UNIQUE` 约束**

软删除场景下，"取消关联"后想重新分配同一对关联（`user_id=1, role_id=1`）是正常业务流，`UNIQUE` 约束会被历史 `deleted=1` 的行阻塞：

```sql
-- ✅ 正确：partial unique index（允许 deleted=1 的历史行与新 deleted=0 行共存）
CREATE UNIQUE INDEX uk_sys_admin_user_role_active
    ON sys_admin_user_role (user_id, role_id)
    WHERE deleted = 0;

-- ❌ 错误：UNIQUE 约束（重新分配同一对关联会因已存在的 deleted=1 行冲突）
CONSTRAINT uk_sys_admin_user_role UNIQUE (user_id, role_id)
```

**3. 业务代码用 `mapper.deleteById()` / `mapper.delete(Wrapper)`**

MyBatis-Plus 全局 `@TableLogic` 自动把 `delete` 转成 `UPDATE ... SET deleted=1, updated_by = ?, update_time = ?`，业务侧无需手动设 deleted，也不准绕过 `delete*` 方法走物理 SQL。

**4. 历史迁移触发时机**

| 当前情况 | 何时迁移 | 迁移动作 |
|---|---|---|
| P1 中间表无 `deleted` 字段 | 切基类时 | DDL 加 `deleted SMALLINT DEFAULT 0` + 改 `UNIQUE` 约束为 partial unique index |
| P1 中间表已有 `UNIQUE` 约束 | 同上 | `DROP CONSTRAINT uk_...` + `CREATE UNIQUE INDEX ... WHERE deleted = 0` |
| 已运行环境的存量数据 | 同上 | 迁移 SQL 加在 `migrate-N-xxx.sql`，不直接改 `init-N-xxx.sql`（init 默认空库） |

> 现状（PR-1 已落地）：4 张中间表 DDL 在 `init-1-初始化后台管理.sql` 中已改为 partial unique index 模式。

#### 3.5.10 P3-now（2026-07-26）扩展段

> 本节为 P3 业务模块新增规范，与 §3.5.1-§3.5.9 的 P0/P1/P2 规范并列。
> 业务侧 V1 必做（小说 6 模块）必须遵守本节。

##### 3.5.10.1 乐观锁（version 字段）

**问题**：业务侧并发场景下（如章节生成时用户同时编辑），缺少乐观锁会导致"最后写者覆盖"丢失更新。

**方案**：
- `BaseAuditEntity.version` 字段加 `@Version`（详见 §3.5.2 表格 ⭐ 行）
- MyBatis-Plus 自动在 `update` SQL 追加 `WHERE version = ?` + `SET version = version + 1`
- 受影响行数为 0 抛 `OptimisticLockerException`，业务层捕获后自行处理

**DO 命名冲突（已知陷阱）**：
- `ai_skill_definition.cacheVersion` 和 `ai_tool_definition.cacheVersion` 是**业务版本号**（缓存失效 / 接口签名 hash），**不是** MP 乐观锁
- 字段重命名：原 `version` → `cache_version`（DDL RENAME COLUMN + Java 字段同步重命名 + Mapper 引用点同步）
- 迁移脚本：`migrate-30-add-version-column.sql`（15 张表加 version + 2 张表 RENAME COLUMN，全部 idempotent）

**业务层处理乐观锁冲突**：
```java
try {
    mapper.updateById(entity);
} catch (OptimisticLockerException e) {
    throw new BizException(ResultCode.NOVEL_INVALID_STATUS_TRANSITION,
            "并发修改冲突，请刷新后重试");
}
```

##### 3.5.10.2 AI 生成失败回滚通用模式（AbstractGenerationService）

**问题**：业务侧 6 个 Service（项目/世界观/角色/大纲/细纲/正文）的"生成中→成功/失败"状态机 + `error_message` 写入逻辑完全重复，复制 6 份不可接受。

**方案**：模板方法模式基类 `com.zzdzz.business.novel.service.generation.AbstractGenerationService<E, REQ, RES>`：
- 基类**不加** `@Transactional`（事务下放让子类控制粒度）
- 5 个抽象方法：getSkillCode / getEntityForUpdate / buildSkillRequest / handleSuccess / buildResponse
- 3 个状态钩子：setGeneratingStatus / setGeneratedStatus / setFailedStatus
- 2 个错误码映射：deriveNotFoundCode / deriveGenerationFailedCode
- 通用方法：updateEntity / recordFailure / currentUserIdOrNull / truncate

**子类使用模板**：详见 `AbstractGenerationService.java` 类注释。

**状态字段语义**（业务侧 V1 必做，6 态 0-5）：
| 状态 | 含义 | 流转来源 |
|---|---|---|
| 0=草稿 | 初始态 | 手动创建 |
| 1=生成中 | AI 在跑 | AbstractGenerationService 开始 |
| 2=已生成 | AI 成功 | AbstractGenerationService 成功 |
| 3=已校对 | 人工审阅通过 | 人工 UI 操作 |
| 4=已发布 | 最终态（锁定） | 人工 UI 操作 |
| 5=生成失败 | AI 异常 | AbstractGenerationService 失败（含 error_message） |

##### 3.5.10.3 业务事件审计（@AuditEvent + AuditEventAspect）

**问题**：业务事件（项目创建 / 大纲生成 / 章节发布）需要审计，但 `ai_audit_log`（P1）只记录 AI 调用，无法覆盖业务事件。

**方案**：业务侧专用审计注解 + 切面：
- `@AuditEvent`（业务侧专用，不污染 ai 模块）：标在业务 Service 方法上
  - `eventType`（必填）：PROJECT_CREATED / CHAPTER_GENERATED 等
  - `entityType`（必填）：表名
  - `entityIdSpel`（可选）：如 `#req.chapterId`
  - `projectIdSpel`（推荐）：按项目隔离
  - `remark`（可选）：支持 SpEL
- `AuditEventAspect`：AOP `@AfterReturning` 拦截，写 `novel_event_log` 表
  - 失败不抛异常（审计不应阻塞业务）
  - SpEL 提取参数（命名参数 + 位置参数 `#p0`）
  - 通过 `UserContext` 拿操作人 userId / userType

**与 ai_audit_log 关系**（互补，不重叠）：
| 维度 | ai_audit_log（已做） | novel_event_log（P3 新建） |
|---|---|---|
| 触发层 | AI 调用层 | 业务 Service 层 |
| 审计内容 | tokens/错误码 | 业务事件 |
| 用途 | AI 调优 / 成本核算 | 业务审计 / 用户行为分析 |
| 写入方式 | AOP 自动（SkillEngine） | @AuditEvent 注解 |

**表结构**：详见 `init-100-novel-tables.sql §⑦`（19 张表中的第 19 张）。

### 3.6 复杂 DTO（QueryDTO / DetailDTO）

#### 3.6.1 QueryDTO（复杂查询请求）

用于多条件组合查询（如下拉联动 / 时间区间 / 多状态筛选），与简单 `FormReq` 的区别：

| 维度 | FormReq | QueryDTO |
|---|---|---|
| 场景 | 单表 CRUD 入参 | 多表 JOIN / 复杂筛选 |
| 校验 | `@Valid` 必填字段 | 多为可选，用 `@Nullable` 标识 |
| 复用 | 通常 1 个 CRUD 配 1 个 | 可能多个 Controller 复用 |
| 是否分页 | 否 | 通常带分页（继承或嵌入 PageReq） |

**强制规范**：
- 路径：`<domain>.api.dto.<TableName>QueryDTO`
- 注解：`@Data` + `@Builder`（不含 toBuilder；DTO 字段可能被 Service 多次 set 后组装）
- 字段命名：`snake_case` → Java `camelCase`，与 DB 列一致

#### 3.6.2 DetailDTO（详情展示结果）

用于详情页 / 列表行的复合展示（通常是 JOIN 多张表的结果），与 `VO` 的区别：

| 维度 | VO | DetailDTO |
|---|---|---|
| 来源 | Service 单表组装 | Service 多表 JOIN 后投影 |
| 不可变 | 是（@Value + final） | **否**（@Data，可被 Service 多次 set 后组装） |
| 暴露范围 | 通常作为 HTTP 响应体 | 可作为内部 Service 返回值，也可直接暴露 HTTP |

**强制规范**：
- 路径：`<domain>.api.dto.<TableName>DetailDTO`
- 注解：`@Data` + `@Builder`（不含 toBuilder）
- **禁止**在 DetailDTO 上加 `@TableName` / `@TableField`——DetailDTO 不直接对应表
- Service 返回 DetailDTO 时，**禁止**让 Mapper 直接返回 DetailDTO（Mapper 接口返回 DO）；由 Service 做 DO → DetailDTO 投影

> 为什么不让 Mapper 直接返回 DTO：MyBatis-Plus `BaseMapper` 自动按字段名映射，DTO 字段名漂移会导致 SQL 列查询不到列，且 DTO 字段语义"组合结果"与 DB 列含义不一致会误导后人。

---

## 4. P1 历史兼容（一句话）

P1 表沿用 `created_at` / `updated_at` 命名、POJO 位于 `auth/admin/entity/`（无 `Entity` 后缀也无 `DO` 后缀，**裸名**如 `AdminUser`），
VO / FormReq 混放在 `auth/admin/dto/`。**新模块强制新规范，历史代码不强制迁移**。

> **P2 过渡条款（POJO 加 DO 后缀的强制时机）**
>
> P1 历史 POJO（如 `AdminUser` / `AdminRole`）在以下任一时机**必须**同步加 `DO` 后缀并迁移到新包路径：
>
> | # | 触发时机 | 必须完成的动作 |
> |---|---|---|
> | 1 | 切到 P2 标准、继承 `BaseAuditEntity` 时 | 类名 `AdminUser` → `AdminUserDO`，包路径 `auth/admin/entity/` → `auth/admin/persistence/entity/` |
> | 2 | 业务改版重写该 POJO 时 | 同上 |
> | 3 | PR 涉及该 POJO 的包路径迁移时 | 同上 |
>
> 在此之前，P1 历史 POJO 维持旧类名（含裸名 / `Entity` 后缀），**不强制改名**。
> **P2-now 新建的 DO 类不允许用裸名或 `Entity` 后缀**——这是硬约束，无例外。

---

## 5. Git 提交规范

采用 [Conventional Commits](https://www.conventionalcommits.org/)（Angular 规范），行业最广泛使用的事实标准。所有 commit 必须同时满足 §5.1 格式规范 + §5.2 原子性规范，缺一不可。

### 5.1 Conventional Commits（约定式提交）

#### 5.1.1 标准格式模板

```
<type>(<scope>): <subject>

<空行>

<body>

<空行>

<footer>
```

#### 5.1.2 type 变更类型（必填，固定取值）

| 值 | 语义 | 示例 |
|---|---|---|
| `feat` | 新功能（feature） | 新增 skill 热 reload |
| `fix` | 修复 bug | 修复 private 模型越权 |
| `docs` | 仅修改文档 / 注释 | 补充规约 / README |
| `style` | 代码格式调整（空格、分号、换行，不改动业务逻辑） | import 排序 |
| `refactor` | 代码重构（无新功能、无 bug 修复） | 抽公共基类 |
| `perf` | 性能优化 | 缓存命中率提升 |
| `test` | 新增 / 修改单元测试、接口测试 | 补单元测试 |
| `chore` | 构建脚本、依赖、工具配置修改 | `pom.xml` / `docker` / `.gitignore` |
| `build` | 构建系统 / 外部依赖变更（与 `chore` 类似，常合并使用） | 升级 Spring Boot 版本 |
| `ci` | CI 配置文件 / 脚本变更 | GitHub Actions / Jenkinsfile |
| `revert` | 回滚之前的 commit | `revert: feat(skill): ...` |

> **不发明新 type**：禁止 `feature` / `bug` / `update` / `misc` 等模糊取值，必须从上表选。

#### 5.1.3 scope 作用域（选填，区分模块 / 表 / 功能）

| scope | 说明 |
|---|---|
| `ai` | AI 框架整体变更（跨 ai-skill / ai-llm / ai-rag） |
| `ai-skill` | Skill 模块 |
| `ai-llm` | LLM 模块（model-router / provider / model config） |
| `ai-model` | AI 模型配置（`ai_provider_config` / `ai_model_config` 表） |
| `ai-rag` | RAG / 知识库 |
| `auth-admin` | 后台管理员域 |
| `auth-client` | 用户端域 |
| `common` | common 公共模块 |
| `sql` | DDL / DML 迁移脚本 |
| `pom` | Maven 多模块 / 依赖管理 |
| `docker` | 容器化 / 编排 |
| `gitignore` | Git 忽略规则 |
| `redis-cache` | Redis 缓存层 |
| `model-router` | LLM 路由层 |

示例：`feat(ai-model): 新增 scope_type、owner_user_id 隔离字段`

#### 5.1.4 subject 简短描述（必填）

- **50 字符以内**
- **动词开头**（现在时）：`add` / `fix` / `optimize` / `refactor` / `remove` / `support` / `upgrade`
- **不加句号**
- **禁止中文长句、模糊描述**（不要写"改了点东西"）

#### 5.1.5 body 详细描述（可选）

- 写清楚**改动原因**、**实现逻辑**、**上下游影响**
- 每条单独一行，**72 字符换行**
- 用 `-` 列表化更清晰
- 涉及数据库变更时，**必须**写明 DDL 文件路径 + 受影响表名

示例：

```
feat(auth-admin): 实现 AdminUser DO 切基类

- 11 个 auth 域 DO 统一 extends BaseAuditEntity
- 类名加 DO 后缀：AdminUser → AdminUserDO
- AuditMetaObjectHandler 从 UserContext.getUserId() 取 Long 类型
- 删本地 @TableLogic（基类接管）
- 跑 migrate-1-统一软删除规范.sql 重命名 created_at → create_time

Refs: §3.5.6 迁移路径
```

#### 5.1.6 footer 尾部备注（可选）

1. 关联需求 / 缺陷单号：`Closes #123` / `Fix #456` / `Refs #789`
2. 破坏性变更：`BREAKING CHANGE: xxx`，**必须**写明迁移路径
3. 共同作者：`Co-authored-by: Name <name@example.com>`

### 5.2 原子性提交（Atomic Commits）

每个 commit **只承载一个独立的逻辑变更**，便于 code review、cherry-pick、`git revert`、`git bisect` 二分定位。

#### 5.2.1 核心原则（5 条）

| # | 原则 | 解释 |
|---|---|---|
| 1 | **一个 commit = 一件事** | 一个新功能 / 一个 bug 修复 / 一次重构 / 一次依赖升级，不混搭 |
| 2 | **提交后项目可构建** | commit 完成后 `mvn compile` 必须通过，不留"半成品状态"进版本库 |
| 3 | **提交后测试可运行** | 涉及业务逻辑必须有对应测试通过；纯文档 / 注释 / 配置变更不强制 |
| 4 | **不混入无关改动** | 顺手做的格式化 / IDE 调整 / 顺手优化要么独立成 commit，要么拆 PR |
| 5 | **粒度适中，不要过碎** | 一个完整特性可拆 3~8 个 commit；过细（如每行一次 commit）反而增加 review 成本 |

#### 5.2.2 拆分粒度指南

| 场景 | 推荐拆法 |
|---|---|
| 涉及 DO 重构 + Service 调用点 + Controller 接口变更 | **拆 3 个 commit**：① 新建 DO / 重构基类 ② 替换 Service 调用 ③ Controller 切换 |
| SQL 迁移 + Java 实体 + Handler + 业务代码 | **拆 4 个 commit**：① DDL 迁移脚本 ② Entity 切基类 ③ Handler 接入 ④ 业务上线 |
| 升级依赖 + 配套代码调整 | **拆 2 个 commit**：① 仅 `pom.xml` 版本号 ② 业务代码适配 |
| 修 bug 同时引入新 feature | **拆 2 个 commit**：① 先 fix ② 再 feat，禁止合一次 |
| PR review 中要求"顺便改的小问题" | **独立 commit**（fix / style 单独一条），不要塞进主 commit |
| 批量重命名（包路径迁移） | **按业务域拆 commit**，每个域一个，不要一次 commit 跨 5 个域 |

#### 5.2.3 反面错误示例（禁止）

| 反面写法 | 为什么错 |
|---|---|
| `git commit -m "更新代码"` | 模糊无意义，无 type / scope |
| `git commit -m "新增模型隔离"` | 无 type 分类 |
| `git commit -m "fix: 修复路由缓存bug."` | 结尾带句号 |
| `git commit -m "feat: 改了很多东西"` | subject 模糊，无法回溯 |
| 一个 commit 同时改 DDL + Entity + Service + Controller + 文档 + 测试 | 原子性破环，无法 `git revert` / cherry-pick |
| 一个 commit 把 5 个不相关 bug fix 合并提交 | review 困难，bisect 定位困难 |
| 提交后 `mvn compile` 失败 / 测试红 | 半成品状态，污染 main 分支 |
| commit 信息与实际改动不符（如 `fix: ...` 实际是 `feat`） | 历史追溯失真 |

### 5.3 配套工具（规范落地）

| 工具 | 作用 | 接入位置 |
|---|---|---|
| `commitlint` + `@commitlint/config-conventional` | 提交时校验格式，**不合规禁止提交** | 配 Husky `commit-msg` 钩子 |
| `Husky` | Git 钩子管理工具 | `package.json` → `husky install` |
| `lint-staged` | 仅对暂存区文件跑 lint / format，防止误改未暂存文件 | 配 Husky `pre-commit` 钩子 |
| `cz-git` / `commitizen` | 交互式命令行，菜单化生成标准 commit 信息 | 配 `git cz` 别名替代 `git commit` |

**最小化落地（推荐）**：

- 后端纯 Maven 项目可仅配 `commitlint` + `Husky`（`pre-commit` 钩子调用 commitlint CLI）
- 前端 Vue / TS 项目配合 `lint-staged` + ESLint + Prettier 自动格式化

> 当前进度（P2-now）：**尚未接入 Husky / commitlint**，PR review 阶段人工核对 §5.1 + §5.2；P3 计划用 Husky + commitlint 强制落地。

### 5.4 PR 自检清单（reviewer 必查）

每次 PR 涉及 commit 历史（squash / rebase / merge），**必须**核对：

- [ ] commit 信息符合 §5.1 格式（`<type>(<scope>): <subject>`）？
- [ ] `type` 取值在 §5.1.2 固定 11 取值内（不发明新词）？
- [ ] `scope` 取值符合 §5.1.3 模块表（不发明新 scope）？
- [ ] `subject` 50 字符内、动词开头、无句号？
- [ ] 涉及业务改动时 `body` 写清了"为什么 / 怎么改 / 影响面"？
- [ ] 涉及数据库变更时 `body` 写明 DDL 文件路径 + 受影响表名？
- [ ] `footer` 关联了 issue / 缺陷单号（`Closes #xxx` / `Fix #xxx`）？
- [ ] 涉及破坏性变更时写了 `BREAKING CHANGE: ...` + 迁移路径？
- [ ] **原子性**：一个 commit 只承载一个独立逻辑变更（详见 §5.2）？
- [ ] 提交后项目可编译（`mvn compile` / `pnpm build` 通过）？
- [ ] 没有把无关改动（顺手格式化 / 顺手优化）混入主 commit？
- [ ] `git log --oneline` 历史可读性强（不出现"update"、"fix bug"等模糊描述）？

**违反任一项的 PR 直接打回，要求修改 commit 信息或拆分 commit 后再 review。**

---

## 6. 修订记录

| 日期 | 修订 |
|---|---|
| 2026-08-14 | 新增 §0 最高设计宗旨：**开发阶段 admin 端与 client 端的权限要完全一致**（仅"登录入口 + token 颁发"与"账号体系本身" 2 项例外），业务权限码 / 菜单路由可见性 / 数据可见范围 / 接口拦截逻辑两端共用同一套；上线后再按业务边界拆权限码与角色分级 |
| 2026-08-14 | 落地 §0：新增 `db/migrate/migrate-61-mirror-client-permissions-to-admin.sql`，镜像 50 个 client permission code（id 段 1901-1950）到 `sys_admin_permission`，并绑给 SUPER_ADMIN + ADMIN 两个 admin 角色（role_permission id 段 5000000+ 和 6000000+）；同步把该 SQL 加入 `run-all.ps1` FILES 列表。USER 角色（client 侧 id=1）已通过 init-81/110/120/130/140/145/355 全量绑定，无需再操作。**前端 router / API 文件 / @RequiresPermission 注解均不动**，仅靠后端权限集合镜像实现 admin ↔ client 接口互通 |
| 2026-08-14 | 修正 §0 范围：`AuthInterceptor` 删除了 6 行端身份硬约束（`/api/admin/**` 仅 ADMIN 可调、`/api/client/**` 仅 CLIENT 可调），改为"只校验 token 是否有效，端身份解耦"；同步把 `/api/client/login` 加入 WHITE_LIST（修复 §0.3 例外 1 的前置依赖，client 登录入口独立白名单化）；E2E 验证 8/8 PASS：admin→client + client→admin 双向打通，无 token/bad token 边界拦截仍正常 |
| 2026-07-25 | 初版：4 字段通用表规范 + SQL 文件规范 + Entity/VO/DTO 命名规范 |
| 2026-07-25 | 新增 §3.5 `BaseAuditEntity` 公共字段基类规范：5 字段（create_time / update_time / deleted / created_by / updated_by）由基类承载，status 不进基类；同步 §1.2 增加 status 不进基类的硬约束 |
| 2026-07-25 | §3.2 升级为强制目录结构（业务域优先）：新增业务域根包表 / 强制子包 / 跨域共享位置 / 互不替代红线 / 历史迁移矩阵 / PR 自检清单；新增 §3.6 复杂 DTO（QueryDTO + DetailDTO）|
| 2026-07-25 | 新增 §3.2.7"为什么需要 persistence 这一层"：把 5 条设计依据（命名边界 / 依赖方向 / 未来扩展 / 反模式抑制 / 生态共识）固化到规范，避免 PR 评审反复回答 |
| 2026-07-25 | §3 数据库实体命名统一为 `<TableName>DO` 后缀（Data Object，阿里 Java 开发手册规范）；§3.1 / §3.3 / §3.5 全文 Entity 提法同步替换为 DO；§4 加 P2 过渡条款明确 P1 历史 POJO 在切基类 / 业务改版 / 包迁移时同步加 DO 后缀；§3 表格扩展 VO / QueryDTO / DetailDTO 完整语义化说明 |
| 2026-07-25 | **PR-1 落地**（auth 域 11 DO 切基类）：§3.5.2 字段类型表更新（`createdBy/updatedBy` `String`/`VARCHAR(64)` → `Long`/`BIGINT`，保留用户 ID 审计追溯能力）；§3.5.3 基类模板 + §3.5.7 MetaObjectHandler 模板同步改为从 `UserContext.getUserId()` 取 `Long`；§3.2.6 PR 自检清单新增 2 条（基类字段类型对齐 + 中间表 partial unique index）；新增 §3.5.9 中间表 exception 条款（4 条硬约束：必须继承基类 + partial unique index + 业务走 `delete*` 软删除 + 历史迁移触发时机）；项目系统名同步由 `novel-generator` 改名为 `lisay-govel-generator`（pom.xml / application.yml / README / Java 模块标识） |
| 2026-07-26 | 新增 §5 Git 提交规范（Angular Conventional Commits 行业标准）：§5.1 标准格式 / type 11 种取值 / scope 模块表 / subject / body / footer；§5.2 原子性提交（5 条核心原则 + 6 种拆分粒度指南 + 8 种反面错误示例）；§5.3 配套工具（commitlint + Husky + lint-staged + cz-git / commitizen）；§5.4 PR 自检清单 12 条（reviewer 必查）。原"修订记录"顺延为 §6 |