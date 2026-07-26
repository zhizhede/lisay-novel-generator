# 小说业务模块设计 v0.6（业务 V1 MVP）

> 日期：2026-07-26 / 作者：AI v0.5 + 用户审 → v0.6 升级  
> 范围：业务侧 V1 必做 6 模块 + 版本管理 + 上下文摘要压缩 + 人工审阅节点  
> 工期：**30 天** / 关联：docs/业务侧要求文档/小说功能生成.md  
> 本版本变更：v0.5 → v0.6（Q1/C Q2/A Q3/A + 发现 1-4 补充）

---

## 1. 范围对齐（业务侧 §15）

| 版本 | 内容 | 状态 |
|---|---|---|
| **V1 必做** | 6 模块（项目/世界观/角色/大纲/细纲/正文）+ 基础版本管理 + 上下文摘要压缩 + 人工审阅节点 + 5 项必做（见 §10）| ✅ 本设计 |
| V2 重要 | 一致性引擎 + 智能上下文检索（RAG）+ 章节分块生成 + 多版本对比 | ⏸ 后续 |
| V3 可选 | 协作 + 跨书知识库 + 自动审查 | ❌ 不做 |

**关键约束**：
- V1 不引入 RAG（V1 用 L1/L3 摘要压缩）
- V1 不引入分块生成（V1 单次生成 3000-5000 字）
- V1 不引入一致性引擎（V1 由人工审阅把关）
- 业务 Skill JSON 配置**与业务代码一起做**（不后置）

### 1.1 现状复用清单（V1 不重写既有基建）

| 既有能力 | 复用方式 | 工作量 |
|---|---|---|
| `BaseAuditEntity`（5 字段）| 19 张 novel_* DO 继承 | 0（继承即用）|
| `@TableLogic` 自动 `WHERE deleted=0` | 19 张表启用 | 0（注解即用）|
| `SkillRegistry.findByCode(String)` | 业务 Service 调用 | 0 |
| `ResultCode` 41xx/42xx/43xx | 业务 Service 抛 BizException | 0 |
| `PageResp<T>`（`common/api/vo/PageResp.java`）| 业务 Controller 用 | 0 |
| `SkillEngine.execute()` | 调 AI 直接用 | 0 |
| `AuditMetaObjectHandler` | 自动写 createTime/updateTime/createdBy/updatedBy | 0 |
| `ai_audit_log` 表 + `AuditLogService` | 业务 AI 调用复用 | 0 |

**V1 必做工作量被大幅摊薄**：原 5 项必做 → 实际 ~1.5 天工作量（详见 §10）

---

## 2. 数据模型（19 张表 + 6 字段审计底座）

### 2.0 BaseAuditEntity 升级（v0.6 新增）

```
BaseAuditEntity 6 字段（含乐观锁）：

├─ createTime  OffsetDateTime  INSERT
├─ updateTime  OffsetDateTime  INSERT_UPDATE
├─ deleted     SMALLINT        @TableLogic + INSERT
├─ createdBy   String          INSERT
├─ updatedBy   String          INSERT_UPDATE
└─ version     Integer         @Version + INSERT（v0.6 新增）
```

**升级影响**：15 张表（5 张 sys_* + 4 张 ai_* + 19 张 novel_* 部分先建）+ 全部 DDL 同步加 `version INT DEFAULT 0`

### 2.1 项目空间（1）

```
novel_project
├─ id BIGSERIAL PK
├─ code VARCHAR(64) UNIQUE
├─ title VARCHAR(128)
├─ genre VARCHAR(32)
├─ style_guide_id BIGINT  →  ai_skill_definition.id
├─ total_chapters INT
├─ status SMALLINT  (0=草稿/1=生成中/2=已生成/3=已校对/4=已发布/5=生成失败)
├─ error_message TEXT  ← v0.6 新增
├─ (BaseAuditEntity 6 字段)
```

### 2.2 世界观（8 张 = 1 总览 + 7 维度子表）

```
novel_worldbuilding  (1:1 关联 project)
├─ id / project_id / overview_summary / consistency_status
├─ error_message TEXT  ← v0.6 新增
├─ (BaseAuditEntity 6 字段)

novel_world_time          (时间背景)
novel_world_location      (地点设定)
novel_world_rules         (世界规则)
novel_world_organizations (组织/势力)
novel_world_power_system  (力量体系)
novel_world_races         (种族)
novel_world_artifacts     (重要物品)

每张子表：id / worldbuilding_id / content TEXT / version INT
```

### 2.3 角色（3 张 = 1 主表 + 2 关联表）

```
novel_character
├─ id / project_id / name / nickname
├─ character_type SMALLINT  (1=主角/2=配角/3=反派/4=工具人)
├─ appearance / personality / speech_style / background / motivation
├─ role_in_story TEXT
├─ error_message TEXT  ← v0.6 新增
├─ (BaseAuditEntity 6 字段)

novel_character_relationship  (M:N 角色关系)
├─ id / character_id / related_character_id
├─ relationship_type VARCHAR(32)  (师徒/恋人/敌对/家人)
├─ description

novel_character_appearance  (M:N 角色出场)
├─ id / character_id / chapter_outline_id
├─ role_in_chapter VARCHAR(32)  (主线/旁观/提及)
```

### 2.4 大纲（3 张 = 卷 + 章 + 情节点）

```
novel_outline_volume  (1:n 关联 project)
├─ id / project_id / volume_no / title / description
├─ error_message TEXT  ← v0.6 新增

novel_outline_chapter  (1:n 关联 volume)
├─ id / volume_id / chapter_no / title
├─ outline_summary TEXT  (一句话梗概)
├─ plot_point_ids INT[]  (引用情节点)

novel_plot_point  (n:n 关联 chapter)
├─ id / project_id / code VARCHAR(32)
├─ title / description / point_type VARCHAR(16)
├─ status VARCHAR(16)  (OPEN/RESOLVED/ABANDONED)
├─ buried_chapter_id / resolved_chapter_id
```

### 2.5 细纲（1 张 + 场景级 JSONB）

```
novel_chapter_outline  (1:n 关联 project + chapter)
├─ id / project_id / outline_chapter_id / chapter_no
├─ summary TEXT  (本章摘要)
├─ conflict TEXT  (核心冲突)
├─ emotion_arc TEXT  (情感弧线)
├─ key_scenes JSONB  (场景列表：[{scene_no, location, characters, content_hint}])
├─ transition_in TEXT  (与上章衔接)
├─ transition_out TEXT  (与下章衔接)
├─ character_ids BIGINT[]  (出场角色)
├─ status SMALLINT
├─ error_message TEXT  ← v0.6 新增
├─ (BaseAuditEntity 6 字段)
```

### 2.6 正文（2 张 = 章节 + 版本）— **v0.6 状态扩展**

```
novel_chapter  (1:n 关联 project + volume)
├─ id / project_id / volume_id / chapter_no / chapter_outline_id
├─ title VARCHAR(256)
├─ content TEXT  (当前版本正文)
├─ word_count INT
├─ current_version_no INT  (指向版本表)
├─ status SMALLINT  ← v0.6 扩展：
│   ├─ 0=草稿
│   ├─ 1=生成中     ← AbstractGenerationService 入口
│   ├─ 2=已生成     ← SkillEngine 成功
│   ├─ 3=已校对
│   ├─ 4=已发布
│   └─ 5=生成失败   ← SkillEngine 异常（v0.6 新增）
├─ error_message TEXT  ← v0.6 新增
├─ (BaseAuditEntity 6 字段)

novel_chapter_version  (版本快照)
├─ id / chapter_id / version_no INT
├─ content TEXT / word_count INT
├─ generated_by VARCHAR(64)  (用户/AI)
├─ generator VARCHAR(64)  (skill_code)
├─ model_code VARCHAR(64)
├─ generated_at TIMESTAMPTZ
├─ remark TEXT
├─ (BaseAuditEntity 6 字段)
```

### 2.7 元数据（1 张 = 索引表）— v0.6 强调与 ai_audit_log 分工

```
novel_event_log  (业务事件审计，V1 新建)
├─ id / project_id / event_type VARCHAR(32)  (PROJECT_CREATED/OUTLINE_GENERATED/CHAPTER_GENERATED/...)
├─ entity_id / entity_type
├─ operator_id BIGINT
├─ operated_at TIMESTAMPTZ
├─ (BaseAuditEntity 6 字段)
```

**与 ai_audit_log 的分工**：

| 维度 | ai_audit_log（P1 已做）| novel_event_log（V1 新建）|
|---|---|---|
| **触发层** | AI 调用层（AOP 自动）| 业务 Service（@AuditEvent 注解）|
| **审计内容** | tokens/错误码/请求响应 | 业务事件（谁/何时/做了什么）|
| **用途** | AI 调优 + 成本核算 | 业务审计 + 用户行为分析 |
| **写入方式** | SkillEngine 内部 | @AuditEvent 切面拦截 |

**两者互补，不重叠**。

**总表数：1 + 8 + 3 + 3 + 1 + 2 + 1 = 19 张**

---

## 3. 包结构 + 通用基类（v0.6 新增）

### 3.1 包结构

```
business/
└── novel/                                          ← 业务域根包（第 6 个）
    ├── controller/
    │   ├── NovelProjectController
    │   ├── NovelWorldbuildingController
    │   ├── NovelCharacterController
    │   ├── NovelOutlineController
    │   ├── NovelChapterOutlineController
    │   ├── NovelChapterController
    │   └── NovelVersionController
    ├── service/
    │   ├── NovelProjectService                    ← 不继承 AbstractGenerationService
    │   ├── NovelWorldbuildingService              ← 不继承
    │   ├── NovelCharacterService                  ← 不继承
    │   ├── NovelOutlineService                    ← extends AbstractGenerationService（outline.v1）
    │   ├── NovelChapterOutlineService             ← extends AbstractGenerationService（chapter-outline.v1）
    │   ├── NovelChapterService                    ← extends AbstractGenerationService（chapter-gen.v1）
    │   ├── NovelContextBuilderService             ← L1/L3 摘要压缩
    │   └── NovelVersionService                    ← 快照/回滚/对比
    ├── persistence/
    │   ├── entity/  (19 个 DO，extends BaseAuditEntity 6 字段)
    │   └── mapper/  (19 个 Mapper)
    └── api/
        ├── vo/    (查询/详情 VO，@Value + @Builder(toBuilder=true))
        ├── form/  (FormReq，@Data + @Valid)
        └── dto/   (QueryDTO + DetailDTO)
```

### 3.2 AbstractGenerationService 基类架构（v0.6 新增）

```
AbstractGenerationService<E, REQ, RES>  (5 个 AI 生成 Service 继承)
├─ generate(REQ req): RES  ← 统一入口，含 try-catch 状态机
│   ├─ entity.setStatus(1)  // 生成中
│   ├─ skillEngine.execute(getSkillCode(), buildSkillRequest())
│   ├─ 成功：entity.setStatus(2) 已生成
│   └─ 失败：entity.setStatus(5) 生成失败 + errorMessage
│
├─ 模板方法（子类实现）：
│   ├─ getSkillCode(): String         // outline.v1 / chapter-outline.v1 / chapter-gen.v1
│   ├─ getEntityForUpdate(REQ req): E
│   ├─ buildSkillRequest(REQ req, E entity): SkillRequest
│   ├─ buildContext(REQ req): Context
│   ├─ handleSuccess(E entity, SkillResponse resp)
│   └─ buildResponse(E entity, SkillResponse resp): RES
│
└─ 常量：
    ├─ STATUS_GENERATING = 1
    ├─ STATUS_GENERATED  = 2
    ├─ STATUS_FAILED     = 5
    └─ CHAPTER_GENERATION_FAILED = 错误码

继承 Service：
├─ NovelOutlineService          (SkillCode=outline.v1)
├─ NovelChapterOutlineService   (SkillCode=chapter-outline.v1)
└─ NovelChapterService          (SkillCode=chapter-gen.v1)
```

**注意**：项目/世界观/角色 **Service 不继承**（不调 AI，纯 CRUD）。

---

## 4. 6 个核心模块的 API 端点（V1 必做）

| 模块 | 端点路径 | 方法 | 鉴权码 |
|---|---|---|---|
| **项目** | `/api/business/novel/project` | GET/POST | 6xx |
| | `/api/business/novel/project/{id}` | GET/PUT/DELETE | 6xx |
| **世界观** | `/api/business/novel/project/{id}/worldbuilding` | GET/PUT | 6xx |
| | `/api/business/novel/project/{id}/worldbuilding/{dimension}` | GET/PUT | 6xx |
| **角色** | `/api/business/novel/project/{id}/character` | GET/POST | 6xx |
| | `/api/business/novel/character/{id}` | GET/PUT/DELETE | 6xx |
| | `/api/business/novel/character/{id}/relationship` | POST/DELETE | 6xx |
| **大纲** | `/api/business/novel/project/{id}/outline` | GET | 6xx |
| | `/api/business/novel/project/{id}/outline/generate` | POST ← **AI 调用 outline.v1** | 6xx |
| | `/api/business/novel/outline/{id}` | PUT | 6xx |
| **细纲** | `/api/business/novel/project/{id}/chapter-outline` | GET | 6xx |
| | `/api/business/novel/project/{id}/chapter-outline/generate` | POST ← **AI 调用 chapter-outline.v1** | 6xx |
| | `/api/business/novel/chapter-outline/{id}` | PUT | 6xx |
| **正文** | `/api/business/novel/chapter/{id}` | GET/PUT | 6xx |
| | `/api/business/novel/chapter-outline/{id}/generate` | POST ← **AI 调用 chapter-gen.v1** | 6xx |
| | `/api/business/novel/chapter/{id}/version` | POST ← 创建快照 | 6xx |
| | `/api/business/novel/chapter/{id}/version/{v}` | GET | 6xx |
| | `/api/business/novel/chapter/{id}/version/{v}/rollback` | POST ← 回滚 | 6xx |

**鉴权码 6xx 段**：6 个业务 controller × 4-5 个端点 = ~30 个权限码（待细化）

---

## 5. 6 种业务 Skill JSON 模板

### 5.1 outline.v1（大纲生成）

```json
{
  "code": "outline.v1",
  "version": 1,
  "category": "novel",
  "system_prompt_template": "你是网文大纲规划师。基于以下信息生成结构化大纲...",
  "input_variables": [
    {"name": "worldSummary", "type": "string", "required": true},
    {"name": "characterSummary", "type": "string", "required": true},
    {"name": "targetStructure", "type": "object", "required": true}
  ],
  "output_schema": {
    "type": "object",
    "properties": {
      "volumes": {"type": "array", "items": {"type": "object"}}
    }
  },
  "llm_params": {"temperature": 0.7, "max_tokens": 4000},
  "enable_rag": false,
  "allow_tool_codes": [],
  "max_tool_loop": 3
}
```

### 5.2 chapter-outline.v1（细纲生成）

```json
{
  "code": "chapter-outline.v1",
  "system_prompt_template": "你是章节细纲规划师...",
  "input_variables": [
    {"name": "outlineSummary", "type": "string"},
    {"name": "charactersInScene", "type": "object"},
    {"name": "previousChapterEnd", "type": "string"}
  ],
  "output_schema": {"summary", "conflict", "keyScenes[]", "emotionArc"},
  "enable_rag": false,
  "allow_tool_codes": []
}
```

### 5.3 chapter-gen.v1（章节正文生成）— **核心 Skill**

```json
{
  "code": "chapter-gen.v1",
  "system_prompt_template": "你是小说家。基于以下细纲生成 3000-5000 字正文...",
  "input_variables": [
    {"name": "chapterOutline", "type": "object"},
    {"name": "charactersInChapter", "type": "object"},
    {"name": "worldDimensions", "type": "object"},
    {"name": "previousChapterEnd", "type": "string"},
    {"name": "styleGuide", "type": "string"}
  ],
  "output_schema": {"type": "string"},
  "llm_params": {"temperature": 0.85, "max_tokens": 6000},
  "enable_rag": false,
  "allow_tool_codes": [],
  "max_tool_loop": 3
}
```

### 5.4 worldview.v1（世界观生成）

```json
{
  "code": "worldview.v1",
  "system_prompt_template": "你是世界观设计师...",
  "input_variables": [{"name": "genre"}, {"name": "timePeriod"}, {"name": "userInput"}],
  "output_schema": {"time", "location", "rules", "organizations", "powerSystem", "races", "artifacts"}
}
```

### 5.5 character.v1（角色生成）

```json
{
  "code": "character.v1",
  "system_prompt_template": "你是角色设计师...",
  "input_variables": [{"name": "characterType"}, {"name": "role"}, {"name": "motivation"}],
  "output_schema": {"appearance", "personality", "speechStyle", "background", "motivation"}
}
```

### 5.6 extend.v1（增量扩展）— V1 占位

```json
{
  "code": "extend.v1",
  "system_prompt_template": "基于已有内容扩展...",
  "enable_rag": false,
  "allow_tool_codes": []
}
```

---

## 6. 与 ai 模块的依赖方向（**单向**）

```
business/novel → ai (SkillEngine / SkillRegistry / SkillDefinition)
                  ai (SkillInvocation → RemoteLlmClient → PG/Redis)

禁止反向依赖：
✗ ai 依赖 business
✗ business 直接调 LlmClient（必须经 SkillEngine）
✗ business 依赖 ai.tool / ai.rag（V1 不存在）
```

---

## 7. 上下文摘要压缩（L1/L3 实现）

```
NovelContextBuilderService.preBuildContext(chapterOutlineId) → ContextBundle

L1 必带（每次生成都注入）：
├─ 主角核心设定（精简 200 字）
├─ 当前细纲（chapterOutline）
├─ 上一章末段（previousChapterEnd 500 字）
└─ 风格指南摘要（styleGuideSummary 200 字）

L3 摘要（长程记忆）：
├─ 前 3 章摘要（前章 chapter_summary 拼接）
└─ 卷主线摘要（volume.description）

总 token 预算 ≤ 8000（L1 + L3 + Skill 输出预留 2000）

超限策略：L3 摘要再压缩（前 3 章 → 前 1 章 + 更早章节用 100 字缩略）
```

**实现位置**：`business.novel.service.NovelContextBuilderService`

---

## 8. 人工审阅节点

```
生成 Skill 返回 → AbstractGenerationService 写 status=1 → 2 → 2/5
                      ↓
                 前端展示"待审阅"状态
                      ↓
        用户操作：接受 → status=3（已校对）
                  修改 → 直接 PUT + status=3
                  重新生成 → 调 Skill 重跑（走 AbstractGenerationService 状态机）
                  不满意 → 给反馈 + 重新生成（带 feedback 参数）
```

**实现位置**：`AbstractGenerationService.generate()` 统一处理（v0.6 重构）

---

## 9. 版本管理（基础版）

```
novel_chapter_version 记录所有历史版本
├─ 触发：每次 AI 生成 + 每次用户修改（生成新 version_no）
├─ 切换：PUT /chapter/{id} { current_version_no: N } → 更新指向
├─ 回滚：POST /chapter/{id}/version/{v}/rollback → 复制旧版本内容到 current
├─ 对比：GET /chapter/{id}/version/{v1},{v2}/diff → 返回差异（V1 简化：返回两版本 + 用户手工对比）

乐观锁：@Version version（v0.6 新增）
├─ 防止并发修改 race condition
├─ 自动递增（MP 自动）
└─ 失败时抛 ObjectOptimisticLockingFailureException
```

**V1 不做**：版本对比 UI / 自动 diff 算法（V2 才做）

---

## 10. DoD（V1 完成判定 · 23 项分级清单 · v0.6）

### 10.1 V1 必做（5 项 · 不做会出事）

| # | 任务 | 状态 | 证据 / 行动 |
|---|---|---|---|
| 2.1 | 审计字段（5 字段：createTime/updateTime/deleted/createdBy/updatedBy）| ✅ 已做 | `BaseAuditEntity` 继承即用 |
| 2.1.4 | version 乐观锁（6 字段扩展）| ⚠️ 半做 | BaseAuditEntity **升级**到 6 字段 |
| 2.2 | 接口契约对齐（SkillRegistry / SkillEngine / LlmClient / ResultCode）| ✅ 已做 | 4/4 接口已就绪（P1/P2-now） |
| 2.3 | 生成失败回滚（status 1→5 + errorMessage）| ❌ 未做 | 待 `AbstractGenerationService` 实现 |
| 2.4 | 软删除字段（`deleted SMALLINT DEFAULT 0`）| ⚠️ 半做 | BaseAuditEntity 提供，19 张 novel_* 表**建表时**启用 |
| 2.5.1 | Chapter status 扩展（4=已发布 / 5=生成失败）| ❌ 未做 | 设计文档 §2.6 v0.6 缺 4/5 |
| 2.5.2 | error_message 字段 | ❌ 未做 | novel_* 主表加 `error_message TEXT` |

### 10.2 V1 简单做（6 项 · 基础能跑）

| # | 任务 | 状态 | 证据 / 行动 |
|---|---|---|---|
| 3.1 | 单元测试 ≥ 30% 覆盖 | ❌ 未做 | 业务模块 0 测试 |
| 3.2 | novel_event_log 审计日志 | ❌ 未做 | @AuditEvent 注解 + 切面实现 |
| 3.3 | 复用 AI 错误码（ResultCode 41xx/42xx/43xx）| ✅ 已做 | 全局复用 |
| 3.4 | 同步等待 AI（V1 不做异步）| ✅ 已做 | SkillEngine.execute() 同步 |
| 3.5 | 基础前端 6 标签页 | ⚠️ 半做 | 前端基建已有，业务侧未建 |
| 3.6 | 基础查询接口 + PageResp | ⚠️ 半做 | `PageResp` 已建，端点未做 |

### 10.3 V2 延后做（12 项 · 不在 V1 范围）

| # | 任务 | 状态 |
|---|---|---|
| 4.1 | 完整测试体系 + 压测 | ❌ V2 |
| 4.2 | 业务监控埋点 + 告警 | ❌ V2 |
| 4.3 | 熔断降级 + 限流 + 重试编排 | ❌ V2 |
| 4.4 | RAG 智能检索 | ❌ V2 |
| 4.5 | 章节分块生成 | ❌ V2 |
| 4.6 | 一致性引擎 | ❌ V2 |
| 4.7 | 多版本对比 UI | ❌ V2 |
| 4.8 | 富文本编辑 | ❌ V2 |
| 4.9 | 协作编辑 | ❌ V2 |
| 4.10 | 跨书知识库 | ❌ V2 |
| 4.11 | 灰度发布 | ❌ V2 |
| 4.12 | 导出功能 + 移动端 + 国际化 | ❌ V2 |

### 10.4 完成判定（DoD 终检）

- [ ] 19 张表 DDL 写完 + `run-all.ps1` 跑通 12+1 个脚本
- [ ] 15 张表（sys_*/ai_*/novel_*）DDL 加 `version INT DEFAULT 0`
- [ ] `BaseAuditEntity` 升级到 6 字段（version 加 `@Version`）
- [ ] 19 个 DO + 19 个 Mapper 骨架完成（继承 BaseAuditEntity）
- [ ] 7 个 Service（含 3 个继承 AbstractGenerationService）
- [ ] 7 个 Controller 的 CRUD 端点（不含 AI 生成端点）
- [ ] `AbstractGenerationService` 基类实现（含状态机 1→2/5）
- [ ] 6 种业务 Skill JSON 注册到 ai_skill_definition 表
- [ ] SkillRegistryInitializer 启动时加载业务 Skill
- [ ] 上下文组装器 NovelContextBuilderService L1/L3 实现
- [ ] `@AuditEvent` 注解 + 切面实现
- [ ] 30 个权限码（6xx 段）注册到 sys_permission 表
- [ ] 用户从创建项目 → 生成大纲 → 生成细纲 → 生成正文 → 审阅 → 版本快照 → 回滚 **全链路跑通**

---

## 11. V2 规划（明确延后，v0.6 新增）

| 任务 | 工作量 | 触发条件 |
|---|---|---|
| 完整测试 + 压测 | 5 天 | V1 上线后 |
| 业务监控 + 告警 | 3 天 | V1 有真实流量后 |
| 熔断降级 + 限流 | 2 天 | V1 用户量 > 100 后 |
| RAG 智能检索 | 7 天 | 业务量大到摘要压缩不够时 |
| 章节分块生成 | 3 天 | V1 章节长度超 5000 字频繁出现 |
| 一致性引擎 | 5 天 | V1 人工审阅不通过率高时 |
| 多版本对比 UI | 3 天 | V1 用户手动对比需求增加 |
| 富文本编辑 | 5 天 | V1 简单 textarea 不够用 |
| 协作编辑 | 7 天 | V2 后期 / V3 |
| 跨书知识库 | 5 天 | V3 启动时 |
| 灰度发布 + 移动端 + 国际化 | 5 天 | V3 启动时 |

**V2 总工作量**：~50 天（独立 sprint，与 V1 业务迭代并行）

---

## 12. 工期估算（30 天，v0.6 更新）

| 阶段 | 天数 | 工作 |
|---|---|---|
| **Day 0** | 1 | BaseAuditEntity 升级 + 15 张表 ALTER version + 19 张 novel_* 表 DDL + AbstractGenerationService + @AuditEvent |
| Day 1-5 | 5 | 项目空间 + 世界观（8 表 + CRUD）|
| Day 6-10 | 5 | 角色 + 关系 + 出场（M:N 表）|
| Day 11-15 | 5 | 大纲 + 细纲（树形 + 场景级 JSONB）|
| Day 16-22 | 7 | 正文生成 + 上下文组装器 + 6 个业务 Skill JSON |
| Day 23-28 | 6 | 版本管理 + 鉴权码 + 基础前端 6 标签页 |
| Day 29-30 | 2 | 集成联调 + 30% 单元测试覆盖 |

---

## 13. 风险与依赖

| 风险 | 应对 |
|---|---|
| 业务侧 §9.1 模板与 systemPrompt 实现细节未对 | 你审 AI 出稿时补 systemPrompt 业务细节（"我是猫"风格指南）|
| 19 张表的 FK 设计复杂度 | 优先用软关联（bigint 引用）+ 应用层校验，避免 PG 外键约束 |
| `novel_chapter_version` 数据膨胀 | V1 仅保留最近 10 个版本 + 归档（V2 再做）|
| 业务 Skill systemPrompt 内容缺 | 你提供"我是猫"风格指南 + 调试期迭代 |
| BaseAuditEntity 升级影响范围 | sys_*/ai_* 表加 version 默认 0，无破坏（半天工作量）|
| AbstractGenerationService 6 个 Service 都要重构 | 抽出后业务清晰，调试简单，符合"约定优于配置" |

---

**字数：约 3200 字（v0.5 = 2900 字 → v0.6 +300 字符合预期）**