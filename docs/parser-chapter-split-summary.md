# 分章功能总结 · v1.0 (2026-08-10)

> 本文档总结 novel-generator 解析流水线阶段 ①（章节切分）的现状、代码结构、测试覆盖、演进路径。
> 适用范围：P3 业务侧 · 解析流水线。

---

## 0. 一句话总结

```
切章 = Layer 1 规则预筛（100% 召回真章节）
   + Layer 2 LLM 验证（确认/修正/补漏/移除）
   + LLM 失败时 graceful degrade（直接用候选清单入库）
```

---

## 1. 需求背景

### 1.1 业务目标

接收用户上传的小说 txt / PDF 转换产物，自动切分章节 → 入库 `novel_parse_chapter` 表 → 进入审核流程 → 后续生成细纲/正文。

### 1.2 关键指标

| 指标 | v4（前天） | v6（今天） | 备注 |
|---|---|---|---|
| 真章节召回率（克苏鲁） | 6/9 = 67% | **9/9 = 100%** | Layer 1 兜底 |
| 切章耗时（克苏鲁 276 KB） | LLM 调用 ~3-5s | **114 ms（仅 Layer 1）** | LLM 可走 graceful degrade |
| LLM 失败处理 | 整段 fail | **候选清单兜底** | 无 LLM 也能跑 |
| offset 精度 | 字符级但偶发 ±50 字符 | **±20% 约束（v6 prompt）** | 防 LLM 幻想 |

### 1.3 真文件活跑验证（克苏鲁的呼唤 txt，276,186 字符，9 篇短篇）

```
Layer 1 v0.2 输出（克苏鲁活跑 114 ms）：
  ✅ 真章节 9/9 = 100% 召回（offset 精确到字节）
  ❌ 误识别 20 条（卷首 1 + 章内节 2 + 注释 17）
  → 误识别可在审核 UI / graceful degrade 阶段剔除
```

---

## 2. 演进阶段

```
┌──────────────────────────────────────────────────────────────────┐
│ v1 (基线 · 纯手工)        ~2026-07                              │
│   切章 = 人工阅读 markdown 模板填字段                            │
│   痛点：解析缺陷 / 题材缺陷 / 群像缺陷 / 算力缺陷 / 约束缺陷      │
└──────────────────────────────────────────────────────────────────┘
        ↓
┌──────────────────────────────────────────────────────────────────┐
│ v4 (P3 · 纯 LLM)          2026-08-08                            │
│   切章 = prompt v4 + LLM 自由识别全文                            │
│   问题：克苏鲁漏 3 篇（疯狂山脉后被吞）/ LLM 抽风 = 整段 fail     │
└──────────────────────────────────────────────────────────────────┘
        ↓
┌──────────────────────────────────────────────────────────────────┐
│ v5 (P3 · prompt 升级)     2026-08-09                            │
│   4 条泛化补丁：目录变体宽类 / 阈值 10% / 章内小节兜底 / 标题强校验│
│   效果：LLM 不再漏 3 篇，但仍依赖 LLM                              │
└──────────────────────────────────────────────────────────────────┘
        ↓
┌──────────────────────────────────────────────────────────────────┐
│ v6 (P3 · Layer 1 + v6)    2026-08-10   ← 当前                    │
│   Layer 1 规则预筛器（v0.2）：                                    │
│     - 复用现有 12 种 ChapterRegex（零重写基础设施）               │
│     - 新增 1 个 Layer 1 独有规则 SHORT_STORY_TITLE                │
│     - 新增 4 个 EXCLUDE 规则                                      │
│     - 启发式 TOC 区段检测（不依赖"目录"关键字）                  │
│     - 真文件活跑 9/9 = 100% 召回                                  │
│                                                                  │
│   Layer 2 LLM 验证（v6 prompt）：                                 │
│     - 接收候选清单，LLM 仅做确认/修正/补漏/移除                    │
│     - ±20% offset 约束防 LLM 幻想                                 │
│                                                                  │
│   Graceful Degrade：                                              │
│     - LLM 抛异常 / 返回空 → 直接采纳候选清单                      │
│     - 整段永不 fail（除非无候选且 LLM 挂）                         │
└──────────────────────────────────────────────────────────────────┘
```

---

## 3. 代码结构

### 3.1 新增文件清单（v6）

```
src/main/java/com/zzdzz/business/novel/service/parser/internal/candidate/
├── RuleKind.java                                    (enum, 3 类语义)
├── CandidateRule.java                               (enum, 16 规则：12 复用 + 1 新 + 4 EXCLUDE)
├── RuleHit.java                                     (record, 证据)
├── ChapterBoundaryCandidate.java                    (@Value+@Builder, 候选)
├── RawHit.java                                      (record, Registry→候选中间态)
├── ChapterBoundaryCandidateGenerator.java           (主类，7 阶段流程)
└── CandidatePromptBuilder.java                      (Phase 2：候选 → XML 段落 + JSON)

src/test/java/com/zzdzz/business/novel/service/parser/internal/candidate/
├── ChapterBoundaryCandidateGeneratorTest.java       (12 单元测试)
└── Layer1KusuluLiveRun.java                         (克苏鲁 txt 真文件活跑)
```

### 3.2 改动文件清单（v6）

```
src/main/java/com/zzdzz/business/novel/service/parser/impl/DefaultChapterSplitService.java
├── 注入 CandidateGenerator + PromptBuilder
├── 双构造器（Spring 装配 + 测试装配）
├── doExecute 改造：Layer 1 → 候选注入 → graceful degrade
├── 新方法 invokeChapterDetectWithCandidates()
└── 新方法 candidatesToBoundaries()

src/test/java/.../DefaultChapterSplitServiceTest.java
└── 14 → 22 用例（+8 Phase 2/3 测试 I-01..I-08）

src/main/resources/db/migrate/migrate-58-register-chapter-detect-skill.sql   (v4 → v5)
src/main/resources/db/migrate/migrate-60-upgrade-chapter-detect-skill-v6.sql (新建 v5 → v6)
```

### 3.3 Layer 1 7 阶段流程

```
A. 行表 + 偏移表（splitLines + computeLineStartOffsets）
B. TOC 区段探测（v0.2 启发式：前 20% 内 SHORT_STORY_TITLE 聚集 ≥ 2 条）
C. 扫描 RawHit（Registry 12 种 + SHORT_STORY_TITLE 自定义）
D. 按 startOffset 去重（RawHitBucket）
E. EXCLUDE 应用（IN_TOC_SECTION + SHORT_BODY_AFTER_TITLE） + 冲突熔断（confidence=0）
F. SHORT_STORY_COLLECTION_BOOST（≥3 个 SHORT_STORY_TITLE → +15 置信度）
G. 排序 + chapterIndex 重编号 + endOffset 计算
```

### 3.4 关键设计取舍

| 决策 | 选择 | 理由 |
|---|---|---|
| 是否重写正则基础设施 | **复用 12 种 ChapterRegex** | 节省 70% 工作量 / 风险可控 |
| 候选清单持久化 | **纯 record 内存对象** | 候选是 LLM 喂入前临时产物，审计通过 NovelParseChapterDO.evidenceJson 覆盖 |
| 规则代码组织 | **硬编码 + 权重字段化** | 暂不上整套热加载（设计稿 §11 推荐） |
| 短文集加成 | **触发 +15（75→90）** | 与 CN_NUMBERED 系列齐平，LLM 决策清晰 |
| EXCLUDE 阈值 | **200 → 500** | 与 SHORT_STORY_TITLE 判定对齐 |
| TOC 检测 | **启发式聚集** | 多数中文电子书无"目录"独立行 |
| 失败兜底 | **graceful degrade** | LLM 抽风不阻塞业务 |

---

## 4. 测试覆盖

### 4.1 单元测试（35/35 BUILD SUCCESS）

| 测试集 | 用例数 | 关键验证 |
|---|---|---|
| `Layer1KusuluLiveRun` | 1 | 克苏鲁真文件活跑（9/9 真章节）|
| `ChapterBoundaryCandidateGeneratorTest` | 12 | U-01 长篇、U-02 bracket vs plain、U-05 短篇集、U-05b 短文集加成、U-05c 单篇无加成、U-03 TOC 排除、U-05d SHORT_BODY、U-07 排序、U-07b endOffset、U-06a/b/c 边界 |
| `DefaultChapterSplitServiceTest` | 22 | 14 旧用例 + 8 Phase 2/3 新用例（I-01..I-08）|

### 4.2 集成路径覆盖（8 个 I-* 用例）

| 编号 | 验证 | 路径类型 |
|---|---|---|
| I-01 | 候选清单注入 userInput（XML 包裹 + 全文 + vars.candidatesJson）| 主路径 |
| I-02 | candidatesToBoundaries 过滤 confidence==0 | 兜底路径 |
| I-03 | LLM 抛异常 → graceful degrade 成功 + Mapper.insert | 兜底路径 |
| I-04 | 无候选 + LLM 抛 → NOVEL_PARSE_CHAPTER_DETECT_FAILED | 异常路径 |
| I-05 | LLM 路径A · 确认候选 | LLM 协作 |
| I-06 | LLM 路径B · 修正标题 | LLM 协作 |
| I-07 | LLM 路径C · 补漏（序章） | LLM 协作 |
| I-08 | LLM 路径D · 移除假阳性 | LLM 协作 |

### 4.3 真文件活跑（Layer1KusuluLiveRun）

```
文件: docs/txt/克苏鲁的呼唤[lunarora.com].txt (276,186 字符 / 9 篇短篇)
耗时: 114 ms（不含 I/O）
真章节召回: 9/9 = 100%
误识别: 20 条（卷首 1 + 章内节 2 + 注释 17）
```

---

## 5. 演进路径

### 5.1 短期（本周内）

| 优先级 | 任务 | 估时 | 价值 |
|---|---|---|---|
| **P0** | 跑真 LLM（GPT-4 / Claude / 通义千问等）走一次 v6 prompt，验证 prompt 真实识别率 ≥ 90% | 1h | 验证 B 选项有效 |
| **P1** | 加 `INTERNAL_SUB_SECTION` 规则（防"十一/十二"被误识为章节）| 0.5d | 克苏鲁误识别 20→17 |
| **P2** | 注释区过滤规则（位置后 80% 行内 + 行长度 < 10 → 排除）| 0.5d | 克苏鲁误识别 17→10 |

### 5.2 中期（2 周内）

| 优先级 | 任务 | 估时 | 价值 |
|---|---|---|---|
| **P0** | 跨题材回归（金庸 / 网文 / 英文 SF / 日译），准确率 ≥ 95% | 3d | 满足 B 档"可上生产" |
| **P1** | 用户审核 UI 接入（按 evidence 展示每条候选）| 2d | 用户修正闭环 |
| **P2** | 用户修正数据回流到 ai_skill_definition 规则库 | 1d | 长期演进 |

### 5.3 长期（1 个月内）

| 优先级 | 任务 | 估时 | 价值 |
|---|---|---|---|
| **P0** | Phase 4 题材配置（金庸 vs 网文 vs 网文差异化阈值）| 2d | 题材自适应 |
| **P1** | Phase 5 v1.0 多语种（JP/EN/KR）| 3d | 国际化 |
| **P2** | 流式处理 + UTF-8 字节 offset（支持 >10 MB 文件）| 2d | 大文件 |
| **P3** | ML 置信度（如果有足够标注数据）| 5d+ | 精度上限 |

### 5.4 当前档位

```
┌──────────────────────────────────────────────┐
│ A 档（能用）：         ✅ 已达成（真跑 9 篇）│
│ B 档（生产可用）：     ⚠️  本周可达成          │
│ C 档（全场景 100%）：   ❌ 不可能（现代派无法切）│
└──────────────────────────────────────────────┘
```

---

## 6. 提交记录（2026-08-10）

```
6aec7a4  feat(parser): 切章服务接入 Layer 1 + 失败兜底 + skill v6 升级
f478aa7  feat(parser): 新增章节边界 Layer 1 规则预筛器
1095bdf  feat(sql): skill prompt 升级 v5（4 条泛化补丁）
```

---

## 7. 关键文件索引

| 文件 | 用途 | 行数 |
|---|---|---|
| `ChapterBoundaryCandidateGenerator.java` | Layer 1 规则预筛主类 | ~440 |
| `ChapterBoundaryCandidate.java` | 候选 record + @Builder | ~80 |
| `CandidateRule.java` | 16 规则枚举（含 baseScore）| ~110 |
| `CandidatePromptBuilder.java` | 候选 → XML/JSON 序列化 | ~80 |
| `DefaultChapterSplitService.java` | 切章服务接入 | +120（变更） |
| `migrate-60-upgrade-chapter-detect-skill-v6.sql` | skill v6 prompt | ~150 |
| `ChapterBoundaryCandidateGeneratorTest.java` | Layer 1 单元测试 | ~310 |
| `Layer1KusuluLiveRun.java` | 真文件活跑 | ~70 |
| `DefaultChapterSplitServiceTest.java` | 接入 + LLM 路径测试 | +220（变更） |

---

## 8. 验收标准（已达成）

- [x] Layer 1 真文件活跑 ≥ 90% 召回（达成 100%）
- [x] LLM 失败时 graceful degrade 不阻塞业务
- [x] 35/35 测试 BUILD SUCCESS
- [x] 3 个原子 commit 按规约提交
- [x] 不修改既有 12 种 ChapterRegex（零基础设施重写）
- [x] skill v6 prompt 与 Java 接入同步发布（联合部署）

---

## 9. 待办（Next Step）

- [ ] P0 · 跑真 LLM 验证 v6 prompt 真实识别率
- [ ] P1 · 加 INTERNAL_SUB_SECTION 规则（防章内节号误识）
- [ ] P1 · 注释区过滤规则
- [ ] P2 · 跨题材回归（金庸/网文/英文 SF/日译）
- [ ] P2 · 用户审核 UI 接入

---

## 10. 引用

- 开发规约：`docs/lisay-govel-generator开发规约.md`
- P3 业务侧 V1 设计：`docs/plans/p3-novel-*.md`
- skill 表结构：`docs/plans/ai-skill-definition.sql`
- BaseAuditEntity 公共字段：`docs/plans/development-standards.md` §3.5

---

**文档版本**：v1.0
**最后更新**：2026-08-10
**作者**：novel-generator 解析流水线