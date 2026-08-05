# 模板化小说生成 · 4 层人设结构化设计 (P4)

> **作者**：AI + 用户确认  
> **日期**：2026-08-02  
> **状态**：决策锁定，待实施  
> **关联文档**：
> - 调研报告：[`skill设计/项目素材体系调研报告.md`](../../skill设计/项目素材体系调研报告.md)
> - 人设模板：[`skill设计/人设及关系性定义模板.md`](../../skill设计/人设及关系性定义模板.md)
> - 回归测试：[`skill设计/回归测试报告_4角色.md`](../../skill设计/回归测试报告_4角色.md)
> - 业务设计：[`2026-07-26-novel-business-design.md`](./2026-07-26-novel-business-design.md) (P3 v0.6)

---

## 0. 决策总览（8 项锁定）

| ID | 决策项 | 锁定方案 | 关键证据 |
|---|---|---|---|
| **D-1** | 4 层 JSON Schema 范围 | Full / Simple / Lite 三级 + 5 层主体 + 顶部元数据 + 写作禁令 + 验收标准 + 6 个拓展可选 | 调研报告 §6.2 + 模板标准版 |
| **D-2** | 11 个素材类目规范 | 8 个已 seed（CHARACTER/SCENE/PLOT/FORESHADOW/WORLDBUILDING/DIALOGUE/QUOTE/SETTING）+ 补 3 个（ITEM/MAGIC_SCROLL/WEAPON） | init-200 § 11 类目 |
| **D-3** | 7 维度世界观子表映射 | 1 总表（novel_worldbuilding）+ 7 子表（time/location/rules/organizations/power_system/races/artifacts） | 设计稿 §2.2 |
| **D-4** | 群像关系总表 schema | 复用 novel_character_relationship，扩展 relation_subtype（MIRROR/COGNITIVE_BIAS）+ 拓展可选字段（mirror_axis/private_view） | 调研报告 §6.3 |
| **D-5** | 4 层模板 Full/Simple/Lite 字段差异 | Full=5 层+元数据+禁令5-6条+验收+8项全局规则+6拓展；Simple=元数据+5层简化+3-5条禁令+简版验收；Lite=速填A/B | 模板标准版 §三 + 回归测试 |
| **D-6** | 写作禁令 → 硬约束机制 | 数量硬校验（min=5, max=6，修复 T-2）+ prompt 末尾独立 `<WRITING_PROHIBITIONS>` 区块 + `character.profile.validate.v1` 反向校验 Skill | 调研报告 §3.3 |
| **D-7** | 题材配置层 | base 通用 + 7 题材 override（玄幻/都市/科幻/历史/古风/西幻/悬疑），存储复用 ai_skill_definition 新增 genre_config JSONB 字段 | 调研报告 §6.6 |
| **D-8** | 模板缺陷 T-1/T-2/T-3 修复 | T-1 evolution_timeline 数组；T-2 数量硬校验；T-3 速填版 "必有台词/反应" 改 array | 回归测试报告 §"暴露的 3 项模板缺陷" |

---

## 1. D-1 · 4 层 JSON Schema 范围（核心）

### 1.1 顶层结构（按 schema 验证顺序）

```jsonc
{
  "$schema": "https://novel-generator.zzdzz/schemas/character-profile/v1.json",
  "template_level": "Full | Simple | Lite",           // 三级模板开关
  "schema_version": 1,

  // ========== 顶部元数据（必填）==========
  "metadata": {
    "character_name": "string",                        // 角色名
    "blank_permission": "INNER_LOCKED_OUTER_LIMITED | INNER_ANCHORED_OUTER_OPEN",  // 留白权限梯度（必选二选一）
    "core_type": "STATIC | EVOLVING",                  // 内核类型
    "source_work": "string",                           // 作品溯源
    "level": "L1 | L2 | L3 | L4",                      // 角色等级
    "character_type": "PROTAGONIST | SUPPORTING | ANTAGONIST | TOOL",  // 业务分类
    "visibility": "PRIVATE | PROJECT | PUBLIC",        // 共享级别（对齐 material.visibility）
    "tags": ["string"]                                 // 题材/标签（对接 material_tag）
  },

  // ========== 1. 外人印象（表层公开展现）==========
  "external_impression": {
    "general_demeanor": "string",                      // 通用姿态（外人看到的常态）
    "view_differences": ["string", "string", "string"],// 视角差异性（≥2-3 条不同观感）
    "constraints": ["string", "string"]                // 约束（不允许什么）
  },

  // ========== 2. 真实底色（深层恒定内核）==========
  "inner_core": {
    "ultimate_fear": "string",                         // 终极恐惧
    "ultimate_desire": "string",                       // 终极渴望
    "self_identity_mechanism": "string",               // 自我认同处理机制
    "constraints": ["string"]                          // 内核约束（保留什么空白/不能偏离）
  },

  // ========== 3. 行为规则 ==========
  "behavior_rules": {
    "default": "string",                               // 常态默认行为
    "trigger_conditions": ["string", "string"],        // 原生触发条件（可空数组）
    "triggered_response": "string",                    // 触发后表现
    "release_conditions": ["string", "string"],        // 解除条件（可空数组）
    "external_forced_state": "string"                  // 外力临时状态（可空字符串）
  },

  // ========== 4. 细节素材库 ==========
  "detail_pool": {
    "mandatory_linked_details": ["string"],            // 必带联动细节（不可删，强制渲染）
    "casual_decorative_details": ["string"]            // 休闲装饰细节（适度留白）
  },

  // ========== 5. 写作禁令（硬约束 5-6 条）==========
  "writing_prohibitions": [                            // 修复 T-2：min=5 max=6
    "禁止…",
    "禁止…",
    "禁止…",
    "禁止…",
    "禁止…"
    // 第 6 条可选
  ],

  // ========== 配套测试验收标准 ==========
  "acceptance_criteria": {
    "pass": ["string", "string"],                      // 通过标准（多个条件）
    "fail_warning": ["string", "string"]               // 缺陷预警
  },

  // ========== 拓展可选模块（按需启用）==========
  "extensions": {
    "multi_identity": {                                // 拓展 1：多身份切换（间谍/潜伏者）
      "enabled": true,
      "identities": [
        {
          "name": "string",
          "trigger": "string",
          "switch_rule": "string"
        }
      ]
    },
    "cognitive_bias": {                                // 拓展 2：角色认知偏差（A 眼中 B ≠ B 真实）
      "enabled": true,
      "viewers": [
        {
          "from_character": "string",                  // 观察者
          "perception": "string"                       // 对目标角色的认知（可与目标真实性格不符）
        }
      ]
    },
    "mirror_link": {                                   // 拓展 3：镜像关系（基础/境遇相似，选择不同）
      "enabled": true,
      "linked_character": "string",                    // 被镜像角色名
      "mirror_axis": "string",                         // 镜像轴描述（什么基础上分叉）
      "divergence_point": "string"                     // 分叉点（哪一次选择不同）
    },
    "evolution_timeline": [                            // 拓展 4：可演化内核·演化时间表（修复 T-1）
      {
        "event_id": "string",                          // 关键事件 ID
        "chapter_no": "int",                           // 章节号
        "old_core_summary": "string",                  // 演化前内核
        "new_core_summary": "string",                  // 演化后内核
        "trigger_condition": "string"                  // 触发条件（剧情事件）
      }
    ],
    "group_rule_override": {                           // 拓展 5：外部强约束豁免
      "enabled": true,
      "scenario": "string",                            // 群体规则场景
      "override_rule": "string"                        // 豁免说明
    },
    "value_conflict": {                                // 拓展 6：理智 vs 本能长期拉扯
      "enabled": true,
      "rational_belief": "string",                     // 理性认知
      "emotional_instinct": "string",                  // 情绪本能
      "long_term_tension": "string"                    // 长期拉扯描写规范
    }
  },

  // ========== 顶层群像关系引用（来自 novel_character_relationship，不嵌入）==========
  "relationship_refs": ["string"],                     // 引用关系记录 ID（D-4 决定独立存储）
  "cognitive_bias_refs": ["string"]                    // 引用认知偏差记录 ID
}
```

### 1.2 三级模板字段差异（D-5）

| 字段 | Full | Simple | Lite |
|---|---|---|---|
| metadata | 全填 | 全填 | 仅 name/blank_permission/level/source_work |
| external_impression | general_demeanor + view_differences(≥3) + constraints(≥2) | general_demeanor + view_differences(≥2) | ❌ |
| inner_core | ultimate_fear + ultimate_desire + self_identity_mechanism + constraints | ultimate_fear + ultimate_desire + self_identity_mechanism | ❌ |
| behavior_rules | 5 件套全填 | default + triggered_response | ❌ |
| detail_pool | mandatory + casual | mandatory | mandatory(数组化，T-3) |
| writing_prohibitions | 5-6 条 | 3-5 条 | ❌ |
| acceptance_criteria | pass + fail_warning | pass | ❌ |
| extensions | 全部可选启用 | 全部关闭 | 全部关闭 |
| relationship_refs | ✅ | ✅ | ✅ |

**Lite（速填版 A）专用形态**：
```jsonc
{
  "template_level": "Lite",
  "metadata": {
    "character_name": "string",
    "blank_permission": "INNER_LOCKED_OUTER_LIMITED | INNER_ANCHORED_OUTER_OPEN",
    "level": "L3 | L4",
    "source_work": "string",
    "belongs_to": "string"                             // 所属团体/事务所
  },
  "function_tags": ["string"],                         // 基本功能标签
  "must_have_reactions": ["string", "string"]          // 修复 T-3：数组化
}
```

**Lite（速填版 B · 群体/L4 路人）**：
```jsonc
{
  "template_level": "Lite",
  "metadata": { "level": "L4" },
  "group_description": "string",
  "tag_words": ["string"],
  "reaction_template": "string"
}
```

### 1.3 信息优先级（写入 Skill 全局规则）

**不可逆优先级**（来自聊天记录 §三）：
```
深层恒定内核 > 行为逻辑机制（常态/应激规则）> 表层公开展现 > 附属补充设定（爱好、习惯、偏好）
```

**强制渲染约束**（修复"附属被吃掉"漏洞）：
- 附属设定不可推翻高层级规则
- 所有场景**尽可能**将附属细节融入心理活动、动作、下意识反应
- 冲突高潮、情绪对峙场景：禁止直接删除附属设定，要求将细节**嵌套进角色基于内核产生的思考**
- 例外：极端紧凑强动作主线（生死搏杀、瞬间逃命）可暂时搁置次要细节

**联动特征与纯装饰的判别**（来自聊天记录 §二）：
- 如果这条小设定能在冲突场景产生**反差心理描写、体现人物思维独特性** → 提升层级，写入 `inner_core` 或 `behavior_rules`
- 如果这条小设定仅作用于日常休闲 → 保留在 `detail_pool.casual_decorative_details`

---

## 2. D-2 · 11 个素材类目规范

### 2.1 init-200 已 seed 8 类目（保留）

| code | name | parent | scope |
|---|---|---|---|
| CHARACTER | 人物 | NULL | GLOBAL |
| SCENE | 场景 | NULL | GLOBAL |
| PLOT | 情节 | NULL | GLOBAL |
| FORESHADOW | 伏笔 | NULL | GLOBAL |
| WORLDBUILDING | 世界观 | NULL | GLOBAL |
| DIALOGUE | 对话 | NULL | GLOBAL |
| QUOTE | 金句 | NULL | GLOBAL |
| SETTING | 设定 | NULL | GLOBAL |

### 2.2 需补 3 类目（执行时新增到 init-200）

| code | name | sort_order | scope | 用途 |
|---|---|---|---|---|
| ITEM | 物品 | 80 | GLOBAL | 重要道具、徽章、信物 |
| MAGIC_SCROLL | 法术/技能 | 85 | GLOBAL | 魔法/技能/异能的具体设定 |
| WEAPON | 武器 | 90 | GLOBAL | 武器图鉴、克制关系 |

### 2.3 与 4 层模板对接

- CHARACTER 类目：`material.payload` 存 4 层结构（D-1 JSON Schema）
- WORLDBUILDING 类目：`material.payload` 存 7 维度子表中的非结构化补充
- SCENE/PLOT/FORESHADOW：与 `novel_chapter_outline` 关联
- ITEM/MAGIC_SCROLL/WEAPON：与 `novel_world_artifacts` 关联

---

## 3. D-3 · 7 维度世界观子表映射

### 3.1 表结构（已存在于 init-100-novel-tables.sql §2.2）

```
novel_worldbuilding            (1:1 关联 project_id)
├─ id / project_id / overview_summary / consistency_status / error_message
└─ BaseAuditEntity 6 字段

novel_world_time               (时间背景)   ├─ id / worldbuilding_id / content TEXT / version INT
novel_world_location           (地点设定)   ├─ …
novel_world_rules              (世界规则)   ├─ …
novel_world_organizations      (组织/势力)  ├─ …
novel_world_power_system       (力量体系)   ├─ …
novel_world_races              (种族)       ├─ …
novel_world_artifacts          (重要物品)   ├─ …
```

### 3.2 JSON Schema（每张子表的 payload）

```jsonc
{
  "dimension_code": "TIME | LOCATION | RULES | ORGANIZATIONS | POWER_SYSTEM | RACES | ARTIFACTS",
  "items": [
    {
      "id": "string",
      "name": "string",
      "description": "string",
      "relations": ["string"],                         // 引用其他维度（如地点引用组织）
      "keywords": ["string"]
    }
  ],
  "consistency_check": {
    "conflicts_with": ["string"],                      // 与其他维度的已知冲突点
    "open_questions": ["string"]                       // 待用户确认的悬而未决问题
  }
}
```

### 3.3 与 worldview.v1 Skill 对接

`worldview.v1` 输入：`{genre, timePeriod, userInput}` → 输出 7 维度子表的 JSON 数组 → 写入 7 张子表 + 更新 `novel_worldbuilding.overview_summary`。

---

## 4. D-4 · 群像关系总表 schema

### 4.1 存储层（复用 + 扩展）

**基础表**（已存在 init-100）：
```sql
novel_character_relationship
├─ id / source_character_id / target_character_id
├─ relation_type VARCHAR(32)   -- 朋友/敌人/师徒/亲属/恋人/对手（保留）
├─ description
├─ strength INT (0-10)
└─ BaseAuditEntity 6 字段
```

**新增字段**（通过 migrate 脚本）：
```sql
ALTER TABLE novel_character_relationship ADD COLUMN IF NOT EXISTS
    relation_subtype VARCHAR(32) DEFAULT NULL,         -- MIRROR / COGNITIVE_BIAS / STANDARD
    mirror_axis TEXT DEFAULT NULL,                     -- 镜像轴描述（什么基础上分叉）
    divergence_point TEXT DEFAULT NULL,                -- 分叉点（哪次选择不同）
    private_view TEXT DEFAULT NULL,                    -- source 眼中 target 的真实看法（认知偏差）
    public_view TEXT DEFAULT NULL;                     -- source 对外的标准态度
```

### 4.2 relation_subtype 枚举

- `STANDARD`：常规关系（朋友/敌人/师徒等）
- `MIRROR`：镜像关系（基础/境遇相似，选择不同 → 演化轨迹相反）
- `COGNITIVE_BIAS`：认知偏差（A 眼中的 B ≠ B 真实自我）

### 4.3 与 4 层模板对接

- `relationship_refs[]` 字段存关系记录 ID，模板引用而非嵌入
- `extensions.mirror_link` 在角色卡层面声明，关系表存具体分叉点
- 双向关系：A→B 与 B→A 各存一行，`private_view` 字段体现视角差异

---

## 5. D-5 · 4 层模板字段差异（与 §1.2 互补）

详见 §1.2 三级模板对比表。

**核心原则**（来自聊天记录 §四）：
1. 四层主体 = **驱动角色行为、心理逻辑的核心引擎（高优先级，决定人物自洽、防OOC）**
2. 日常爱好、习惯、小癖好、饮食偏好、休闲方式 = **表层附属点缀（低优先级装饰信息）**
3. 区分清晰后，模板可承载群像项目批量生产

---

## 6. D-6 · 写作禁令 → 硬约束机制（修复 T-2）

### 6.1 三重硬约束

**约束层 1：Schema 层硬校验**
```java
@Valid
@Size(min = 5, max = 6, message = "写作禁令必须为 5-6 条")
private List<String> writingProhibitions;
```

**约束层 2：Skill 输入校验（AI 生成前）**
- `character.profile.generate.v1` 在 prompt 末尾追加：
  ```
  <WRITING_PROHIBITIONS count="5|6">
  1. 禁止...
  2. 禁止...
  ...
  </WRITING_PROHIBITIONS>
  ```
- LLM 必须按此约束生成内容；Prompt 模板硬编码计数要求

**约束层 3：反向校验 Skill**
- `character.profile.validate.v1`：输入生成的角色卡 + 上下文 → 输出违规列表（哪条禁令被违反）
- 调用链路：`character.profile.generate.v1` → 生成 → `character.profile.validate.v1` → 检测违规 → 重新生成（最多 2 次）

### 6.2 校验 Skill JSON Schema（草稿）

```jsonc
{
  "code": "character.profile.validate.v1",
  "version": 1,
  "category": "novel",
  "system_prompt_template": "你是角色一致性校验员。请基于以下材料检查角色卡是否违反写作禁令...",
  "input_variables": [
    {"name": "characterCard", "type": "object", "required": true},
    {"name": "generatedContent", "type": "string", "required": true},
    {"name": "writingProhibitions", "type": "array", "required": true}
  ],
  "output_schema": {
    "type": "object",
    "properties": {
      "violations": {"type": "array", "items": {"type": "string"}},
      "passed": {"type": "boolean"},
      "suggestions": {"type": "array"}
    }
  },
  "llm_params": {"temperature": 0.1, "max_tokens": 1500}
}
```

---

## 7. D-7 · 题材配置层（base + override）

### 7.1 存储位置

复用 `ai_skill_definition` 表，新增 `genre_config JSONB` 字段（不新建表）：
```sql
ALTER TABLE ai_skill_definition ADD COLUMN IF NOT EXISTS
    genre_config JSONB DEFAULT NULL;
```

### 7.2 genre_config JSON Schema

```jsonc
{
  "base": {
    "name": "通用模板",
    "narrative_rhythm": "string",                      // 叙事节奏基线
    "common_conflicts": ["string"],                    // 常见冲突类型
    "default_prohibitions_prefix": ["string"]          // 默认前置禁令
  },
  "genre_overrides": {
    "xuanhuan": {                                     // 玄幻
      "name": "玄幻",
      "narrative_rhythm": "升级打怪+境界突破",
      "common_conflicts": ["宗门争斗", "天骄对决", "秘境探险"],
      "default_prohibitions_prefix": ["禁止主角无脑碾压同阶天才"],
      "style_keywords": ["境界", "功法", "灵根", "渡劫"]
    },
    "dushi": { "name": "都市", "...": "..." },
    "kehuan": { "name": "科幻", "...": "..." },
    "lishi": { "name": "历史", "...": "..." },
    "gufeng": { "name": "古风", "...": "..." },
    "xihuan": { "name": "西幻", "...": "..." },
    "xuanyi": { "name": "悬疑", "...": "..." }
  }
}
```

### 7.3 与 Skill prompt 对接

- `chapter-gen.v1` / `character.profile.generate.v1` 在生成前查 `genre_config` → 注入 prompt：
  ```
  <GENRE_OVERRIDE genre="xuanhuan">
  - 叙事节奏：升级打怪+境界突破
  - 常见冲突：宗门争斗/天骄对决
  - 风格关键词：境界/功法/灵根/渡劫
  </GENRE_OVERRIDE>
  ```

---

## 8. D-8 · 模板缺陷 T-1/T-2/T-3 修复

### 8.1 T-1 · 可演化内核·演化时间表

```jsonc
{
  "extensions": {
    "evolution_timeline": [
      {
        "event_id": "TournamentDefeat_001",
        "chapter_no": 47,
        "old_core_summary": "必须靠有趣赢得同伴位置",
        "new_core_summary": "可以安静存在、被无趣地接受",
        "trigger_condition": "决赛失败后被队友明确安慰'你在就行'"
      }
    ]
  }
}
```

**校验规则**：
- `core_type: STATIC` 时，`evolution_timeline` 必须为空数组
- `core_type: EVOLVING` 时，建议至少 1 个节点（不强制）

### 8.2 T-2 · 写作禁令数量硬校验

见 §6.1 三重硬约束。

### 8.3 T-3 · 速填版 "必有台词/反应" 数组化

```jsonc
{
  "template_level": "Lite",
  "must_have_reactions": [
    "先生/好的",
    "辅助信息传递",
    "沉稳点头"
  ]
}
```

---

## 9. 实施落地清单（执行 todo）

| todo ID | 产出物 | 涉及 D |
|---|---|---|
| complete-do-mapper | 12 张 DO/Mapper（含 novel_worldbuilding + 7 子表 + volume + outline_node + relationship + appearance） | D-3, D-4 |
| seed-skills | 7 个业务 Skill JSON（outline / chapter-outline / chapter-gen / worldview / character / chapter-extend / postscript） + character.profile.validate.v1 | D-6, D-7 |
| four-layer-json-schema | D-1 JSON Schema 文档（本文档已定义）+ Java 校验类 `CharacterProfileValidator` | D-1, D-5, D-8 |
| business-services-controllers | 6 大业务 Service + Controller + `CharacterProfileService`（操作 material.payload JSONB）+ `NovelCharacterRelationshipService`（扩展镜像/认知偏差） | D-3, D-4 |
| spi-context-loader | `ChapterGenContextLoader` 升级 SPI L1/L2/L3 + 写作禁令注入 | D-6 |
| material-layer | Material 业务层 + 11 类目 seed（含补 3 个 ITEM/MAGIC_SCROLL/WEAPON） + 标签扩展 | D-2 |
| frontend-six-tabs | 4 层结构可视化编辑器 + 写作禁令计数器 + 镜像关系标注界面 | D-1, D-5 |
| verify-scripts | verify-p3-worldview.ps1 + verify-p3-material.ps1 + verify-p3-character 扩展（写作禁令硬校验） | D-1, D-6, D-8 |
| e2e-smoke | 端到端冒烟 + 30% 单测覆盖 | 全部 |

---

## 10. 风险与备选方案

### 风险 1：JSON Schema 灵活度 vs 校验严格度

- **风险**：写作禁令硬校验可能拒绝合法的"少于 5 条"角色卡（如 L4 路人无写作禁令）
- **应对**：Lite 模板（速填 B）明确不要求 `writing_prohibitions` 字段

### 风险 2：题材配置层维护成本

- **风险**：7 类题材 × 多字段 × 多 Skill 维护复杂度高
- **应对**：仅在 `chapter-gen.v1` / `character.profile.generate.v1` 两个核心 Skill 启用题材配置；其他 Skill 用 base 默认

### 风险 3：演化时间表依赖剧情事件

- **风险**：演化节点由作者预定义，但剧情可能不按预期发展
- **应对**：`evolution_timeline` 为可选字段；LLM 在生成时可建议新节点（写入 suggestion 字段，由用户确认）

---

## 11. 验收标准（DoD）

### 11.1 决策层 DoD

- [x] D-1 JSON Schema 范围锁定
- [x] D-2 11 类目规范锁定（含补 3 类）
- [x] D-3 7 维度子表映射锁定
- [x] D-4 关系表 schema 锁定（含扩展字段）
- [x] D-5 4 层字段差异锁定
- [x] D-6 写作禁令硬约束机制锁定
- [x] D-7 题材配置层锁定
- [x] D-8 T-1/T-2/T-3 修复锁定

### 11.2 业务层 DoD（后续 todo 验证）

- [ ] 12 张 DO/Mapper 通过 `mvn compile` 与 `mvn test-compile`（0 错误）
- [ ] 7 个业务 Skill JSON 注册成功（`SkillRegistryInitializer` 加载 OK）
- [ ] 6 大业务 Service + Controller 通过 `mvn test`（0 failures）
- [ ] Material 业务层 + 11 类目 seed 通过 verify-p3-material.ps1
- [ ] 4 层 JSON Schema + 校验类通过单元测试
- [ ] 写作禁令 5-6 条硬校验通过单测（少于 5 / 多于 6 都拒绝）
- [ ] 演化时间表字段通过单测（STATIC 时拒绝非空，EVOLVING 时接受）
- [ ] SPI L1/L2/L3 上下文组装端到端可运行
- [ ] 前端 6 标签页 + 4 层可视化编辑器可交互
- [ ] 端到端冒烟：项目→角色 4 层→大纲→细纲→正文×10 章 全链路跑通

---

**字数：约 5800 字 / 决策：8 项全部锁定 / 实施 todo：10 个**