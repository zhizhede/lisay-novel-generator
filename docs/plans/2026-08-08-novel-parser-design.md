# 小说解析功能设计文档

**创建时间**：2026-08-08
**状态**：待评审 → 待实施
**工时**：14 天（拆为 M1+M2+M3 三迭代）

---

## 1. 概述

### 1.1 目标

提供"导入 TXT 小说 → 自动解析 → 入库素材库"的能力，用户导入小说后系统自动：
- 切分章节
- 提取每章章纲
- 抽取人物（含跨章聚合）
- 聚合全书大纲

200 万字级别目标性能：完整解析 < 60 分钟（单进程 + LLM 串行调用）。

### 1.2 与现有模块的关系

`novel-parser` 是 P3 业务的"导入侧"，与现有 P3 Day 0 的"创作侧"并列：

| 维度 | 解析侧（新） | 创作侧（已有） |
|---|---|---|
| 输入 | TXT 文件 | 用户指令 / 素材引用 |
| 输出 | material / novel_chapter 等 | 新生成章节 |
| 阶段 | 切章 → 章纲 → 人物 → 全书大纲 | 大纲 → 细纲 → 章节 |
| LLM 角色 | 抽取 / 聚合 | 生成 / 续写 |

两者通过 `material` 表 + `novel_*` 业务表打通：解析产生的数据可被创作侧直接消费。

---

## 2. 关键决策汇总（brainstorming 结果）

| 决策点 | 选择 | 理由 |
|---|---|---|
| 章节识别 | 内置正则 + 自动探测 | 12 种正则覆盖 95% 场景，UI 可手动覆盖 |
| AI 调用 | LLM 全包 | 语义质量最高；切章用本地正则避免费 token |
| 进度反馈 | SSE 流式 + 分阶段 | 实时、断线可重连、用户感知好 |
| 分片策略 | 流式读取 + 边读边切 | 内存友好；不需要额外"分片表"（章节即天然 work item） |
| 存储模型 | 混合：章节业务表 + 其他 material | 章节复用现有查询；人物/大纲/章纲走素材库 |
| 项目关联 | 必须选项目 + 一键创建 | 明确归属 + 零摩擦 |
| 容错策略 | 指数退避 2-3 次 + partial success | 限流/网络自动恢复，长期失败不阻塞 |
| UI 集成 | 导航栏独立入口 + 项目库快捷 | 双路径覆盖（主入口 + 上下文入口） |
| 中间审核 | 切章后停 30s + AI 对话框 | 切章是最高频误识别环节，校对成本极低 |
| 可编辑性 | 完全可编辑 | 导入后用户能基于素材写新小说 |
| 超长章 RAG | 现在就建 + 拆 3 迭代 | 硬截断丢内容，RAG 必做；3 迭代避免一次性大爆炸 |

---

## 3. 架构概览

### 3.1 后端模块结构

```
business/novel/parser/
├── api/
│   ├── ParseController.java          # REST: POST /parse (multipart upload)
│   ├── ParseStreamController.java    # SSE: GET /parse/{jobId}/stream (进度推送)
│   └── dto/                          # Form / VO
├── domain/
│   ├── ParseJob.java                 # 任务实体
│   ├── ParseStage.java               # 阶段枚举
│   └── ParseJobStatus.java           # 状态枚举
├── service/
│   ├── NovelParserService.java       # 4 阶段协调器
│   ├── splitter/
│   │   ├── ChapterSplitter.java      # 阶段①：流式正则切章
│   │   └── ChapterRegexRegistry.java # 12 种章节正则集合
│   ├── chunk/
│   │   └── StreamingChunkReader.java # 流式分片读取器
│   ├── outline/
│   │   ├── ChapterOutlineService.java   # 阶段②：每章 LLM 章纲
│   │   └── BookOutlineService.java     # 阶段④：全书大纲聚合
│   ├── character/
│   │   └── CharacterExtractService.java # 阶段③：每章人物 + 跨章聚合
│   └── rag/
│       ├── RagService.java           # 门面（封装 prepareChapterContext）
│       ├── RagIndexer.java           # 索引接口
│       └── RagRetriever.java         # 检索接口
└── infrastructure/
    ├── SseProgressEmitter.java       # SSE 推送 helper
    └── ParseJobExecutor.java         # 异步执行器（与 AbstractGenerationService 复用思路）
```

### 3.2 前端模块结构

```
generator-client-ui/src/views/NovelImport/
├── NovelImportList.vue               # 导入列表（任务历史）
├── NovelImportWizard.vue             # 4 步向导
├── ChapterReviewPanel.vue            # 切章审核 + AI 对话框
└── ParseProgressStreamer.vue         # SSE 进度展示
```

### 3.3 与现有模块的交互

```
                    ┌──────────────────┐
                    │  client/admin UI │
                    └────────┬─────────┘
                             │ HTTP/SSE
                             ▼
                  ┌────────────────────┐
                  │  ParserController  │
                  └─────────┬──────────┘
                            │
                ┌───────────┼───────────┐
                ▼           ▼           ▼
       ┌──────────┐  ┌──────────┐  ┌──────────┐
       │ Splitter │  │ LLM 编排 │  │ RAG      │
       └────┬─────┘  └────┬─────┘  └────┬─────┘
            │             │             │
            └─────────────┼─────────────┘
                          ▼
                  ┌──────────────────┐
                  │ material 表      │
                  │ novel_chapter 表 │
                  │ novel_parse_* 表 │
                  └──────────────────┘
                            ▲
                            │ (创作侧读取)
                            │
                  ┌──────────────────┐
                  │ 现有 5 库 Service │
                  └──────────────────┘
```

---

## 4. 数据模型

### 4.1 新增 5 张表

```sql
-- 1. 解析任务主表
CREATE TABLE novel_parse_job (
    id              BIGINT PRIMARY KEY,
    project_id      BIGINT NOT NULL,
    file_name       VARCHAR(255) NOT NULL,
    file_size       BIGINT,
    file_hash       CHAR(64),                                 -- SHA-256，重复检测
    total_chapters  INT DEFAULT 0,
    total_chars     BIGINT DEFAULT 0,
    current_stage   VARCHAR(32) NOT NULL DEFAULT 'PENDING',   -- PENDING/SPLIT/CHAPTER_OUTLINE/CHARACTER/BOOK_OUTLINE/REVIEW_WAITING/DONE/FAILED
    progress_pct    SMALLINT DEFAULT 0,
    error_message   TEXT,
    review_deadline TIMESTAMPTZ,                              -- 30s 倒计时到期时间
    -- BaseAuditEntity 6 字段：create_time/update_time/deleted/created_by/updated_by/version
);
CREATE INDEX idx_parse_job_project ON novel_parse_job(project_id) WHERE deleted=0;
CREATE INDEX idx_parse_job_stage   ON novel_parse_job(current_stage) WHERE deleted=0;

-- 2. 章节单元
CREATE TABLE novel_parse_chapter (
    id               BIGINT PRIMARY KEY,
    job_id           BIGINT NOT NULL,
    chapter_no       INT NOT NULL,                            -- 任务内全局唯一
    raw_title        VARCHAR(256),                            -- 章节原始标题（正则匹配结果）
    raw_text         TEXT,                                     -- 章节原文
    char_count       INT,
    truncated        SMALLINT NOT NULL DEFAULT 0,             -- 是否被 RAG/截断处理
    outline_status   SMALLINT NOT NULL DEFAULT 0,             -- 0=PENDING 1=RUNNING 2=DONE 3=FAILED
    outline_id       BIGINT,                                   -- 关联 material.id (type=CHAPTER_OUTLINE)
    outline_error    TEXT,
    novel_chapter_id BIGINT,                                   -- 关联 novel_chapter.id
    -- BaseAuditEntity 6 字段
);
CREATE UNIQUE INDEX uk_parse_chapter_job_no ON novel_parse_chapter(job_id, chapter_no) WHERE deleted=0;

-- 3. 阶段日志（事件溯源 + 断点恢复）
CREATE TABLE novel_parse_log (
    id           BIGINT PRIMARY KEY,
    job_id       BIGINT NOT NULL,
    stage        VARCHAR(32) NOT NULL,
    event_type   VARCHAR(32) NOT NULL,                        -- STAGE_START/STAGE_PROGRESS/STAGE_DONE/CHAPTER_DONE/CHARACTER_DONE/REVIEW_WAIT/ERROR
    payload      JSONB DEFAULT '{}'::jsonb,
    created_time TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    -- 不走 BaseAuditEntity（日志表，无需审计）
);
CREATE INDEX idx_parse_log_job ON novel_parse_log(job_id, created_time);

-- 4. 人物抽取（跨章聚合 + 关联 material CHARACTER）
CREATE TABLE novel_parse_character (
    id                BIGINT PRIMARY KEY,
    job_id            BIGINT NOT NULL,
    chapter_no        INT,                                      -- 首次出现章节
    raw_name          VARCHAR(64) NOT NULL,                     -- 抽取原始名
    normalized_name   VARCHAR(64),                              -- 归一化名
    appearances       INT DEFAULT 1,                            -- 跨章出现次数
    mention_chapters  JSONB DEFAULT '[]'::jsonb,                -- [1,3,5,...]
    material_id       BIGINT,                                   -- 关联 material.id
    -- BaseAuditEntity 6 字段
);

-- 5. M1: BM25 索引（paragraph-level，M3 升级加 embedding 列）
CREATE TABLE novel_parse_chapter_rag (
    chapter_id   BIGINT NOT NULL,
    paragraph_id INT NOT NULL,
    text         TEXT NOT NULL,
    tf           JSONB DEFAULT '{}'::jsonb,                    -- 词频 Map
    doc_len      INT NOT NULL,
    PRIMARY KEY (chapter_id, paragraph_id)
);
CREATE INDEX idx_parse_rag_chapter ON novel_parse_chapter_rag(chapter_id);
-- M3 加：ALTER TABLE novel_parse_chapter_rag ADD COLUMN embedding vector(1536);
-- M3 加：CREATE INDEX idx_parse_rag_embedding ON novel_parse_chapter_rag USING ivfflat (embedding vector_cosine_ops);
```

### 4.2 复用现有表 + 微调

| 表 | 改动 |
|---|---|
| `material` | **新增 2 个 type 值**：`CHAPTER_OUTLINE` / `BOOK_OUTLINE`（已有 `source_type='NOVEL_PARSE'` 槽位） |
| `novel_chapter` | 无改动（章节正文落库） |
| `novel_project` | **新增** `type SMALLINT DEFAULT 0`（0=原创 / 1=导入） |

### 4.3 字符集检测策略

- 扫前 1KB BOM：UTF-8 BOM → UTF-8；UTF-16 BOM → UTF-16
- 无 BOM → 默认 UTF-8 → 捕获 `MalformedInputException` → 回退 GBK

---

## 5. 4 阶段流程

### 5.1 全流程图

```
上传 TXT
   ↓
① 流式切章（本地正则，秒级）
   ↓
切章结果入库 → 用户审核（30s 倒计时 + AI 对话框）
   ↓ (确认)
② 章纲生成（每章 LLM + RAG top-K）
   ↓
③ 人物抽取（每章 LLM + 跨章聚合）
   ↓
④ 全书大纲（LLM 聚合所有章纲 + 人物）
   ↓
DONE
```

### 5.2 阶段①：流式正则切章（本地，无 LLM）

**内置 12 种章节正则**：

```
1. 【第N章 ...】 / 【第N章】           2. 第N章 ...
3. 第N回 ...                          4. 第N节 ...
5. 第N卷 第N章                         6. Chapter N / CHAPTER N
7. CHAPTER N: title                   8. Part N / Section N
9. 序章 / 楔子 / 引子                  10. 终章 / 尾声 / 后记 / 番外
11. 第001章（带前导零）                12. N、标题（短篇集）
```

**核心代码**：

```java
class ChapterSplitter {
    private static final int MAX_CHAPTER_BUFFER = 50 * 1024;  // 50KB
    
    public List<RawChapter> split(InputStream in) throws IOException {
        List<RawChapter> result = new ArrayList<>();
        StringBuilder buffer = new StringBuilder();
        String currentTitle = null;
        int chapterNo = 0;
        
        try (var reader = new BufferedReader(
                new InputStreamReader(in, detectCharset(in)), 8192)) {
            String line;
            while ((line = reader.readLine()) != null) {
                Optional<ChapterMatch> match = ChapterRegexRegistry.match(line);
                if (match.isPresent()) {
                    if (currentTitle != null || buffer.length() > 0) {
                        // flush 上一章
                        result.add(new RawChapter(++chapterNo, currentTitle, buffer.toString()));
                    }
                    currentTitle = match.get().title;
                    buffer.setLength(0);
                } else {
                    if (buffer.length() + line.length() > MAX_CHAPTER_BUFFER) {
                        // 异常长章强制 flush
                        result.add(new RawChapter(++chapterNo, currentTitle + " [TRUNCATED]", buffer.toString()));
                        buffer.setLength(0);
                    }
                    buffer.append(line).append('\n');
                }
            }
            if (currentTitle != null || buffer.length() > 0) {
                result.add(new RawChapter(++chapterNo, currentTitle, buffer.toString()));
            }
        }
        return result;
    }
}
```

**性能预算**：200 万字 = 4MB → 流式读取不超 50KB 内存，切章 < 1 分钟（纯本地正则）。

### 5.3 阶段②：章纲生成（每章 LLM）

**Prompt 模板**：

```text
你是小说章纲提炼专家。基于【本章原文】+【前后章摘要】生成 200-400 字章纲。

输出 JSON：
{
  "summary": "本章 200-400 字摘要",
  "key_events": ["事件1", "事件2", ...],
  "pov_character": "本章 POV 角色",
  "emotion_arc": "开头→结尾的情感变化",
  "supporting_characters": ["配角1", "配角2"],
  "foreshadow": ["伏笔1", "悬念2"]
}

【本章原文】
{chapter_context}

【前章摘要】
{prev_outline ?? "（无）"}

【后章摘要】
{next_outline ?? "（无）"}
```

**`chapter_context` 来源**（详见 §6 RAG）：

| 章节字数 | 处理 |
|---|---|
| ≤ 8000 | 直接全文 |
| 8000-30000 | RAG top-5 段落 ≈ 2500 字 |
| > 30000 | RAG top-8 + 章节首 2000 + 章节尾 1000 字 |
| > 100000 | 强制标 `truncated=true`，兜底 |

**入库**：
- 1 条 `material`（type=CHAPTER_OUTLINE, payload=LLM 输出 JSON, source_type=NOVEL_PARSE, source_ref=jobId）
- 1 条 `novel_chapter`（章节正文落库）
- 关联：`novel_parse_chapter.outline_id` / `novel_parse_chapter.novel_chapter_id`

### 5.4 阶段③：人物抽取（每章 LLM + 跨章聚合）

**两步**：

1. **逐章抽取**：每章 LLM 输出 `[{name, role: POV|配角|提及, first_appearance}]`
2. **跨章聚合**：把所有抽取结果一次性给 LLM，让它做**同名合并 + 别名归一**，输出 `Map<normalized_name, [chapters...]>`

**逐章 Prompt**：

```text
你是人物识别专家。基于本章正文，列出所有出场人物（含 POV、配角、被提及的人名）。

JSON 输出：
[
  {"name": "姓名", "role": "POV|配角|提及", "first_appearance": true|false},
  ...
]
```

**聚合 Prompt**：

```text
你是人物同名合并专家。基于【所有章的人物抽取结果】做：
1. 同名合并（"李逍遥"和"逍遥"合并）
2. 别名归一（输出 normalized_name）

JSON 输出：
[
  {"normalized_name": "李逍遥", "raw_aliases": ["逍遥", "李公子"], "mentions": [{"chapter": 1, "role": "POV"}, ...]},
  ...
]
```

**入库**：
- `material(type=CHARACTER, payload={personality, background, role_in_book, normalized_aliases})`
- `novel_parse_character`（首次出现章节 + mention_chapters 列表）

### 5.5 阶段④：全书大纲（LLM 聚合）

**输入**：所有章纲 + 人物列表（结构化 JSON）

**Prompt**：

```text
你是小说大纲专家。基于【章纲列表】+【人物列表】生成 3000-5000 字全书大纲。

JSON 输出：
{
  "main_plot": "故事主线（开端/发展/高潮/结局）",
  "core_conflict": "贯穿全书的矛盾",
  "theme": "主题/核心思想",
  "volumes": [
    {"volume_no": 1, "title": "卷名", "theme": "卷主题"},
    ...
  ],
  "key_character_arcs": [
    {"name": "角色名", "arc": "人物弧光描述"},
    ...
  ]
}
```

**入库**：`material(type=BOOK_OUTLINE, payload=JSON)`，不关联业务表（用户在终态决定怎么用）。

---

## 6. RAG 集成（M1 BM25 → M3 向量化）

### 6.1 接口门面（实现不变，调用方零改动）

```java
public interface RagIndexer {
    void indexChapter(long chapterId, String text);
}

public interface RagRetriever {
    List<String> retrieve(long chapterId, String query, int topK);
}

@Service
public class RagService {
    public String prepareChapterContext(long chapterId, String fullText, String query, int tokenBudget) {
        if (fullText.length() <= 8000) return fullText;        // 短章直接全文
        if (fullText.length() > 100000) {
            // 异常超长章：截断策略
            return fullText.substring(0, 2000) + "\n...\n" + fullText.substring(fullText.length() - 1000);
        }
        List<String> topK = retriever.retrieve(chapterId, query, Math.min(8, tokenBudget / 500));
        return String.join("\n\n---\n\n", topK);
    }
}
```

### 6.2 M1：BM25 实现（4 天）

**算法**：
- 索引：按段落（500 字/段）切分 → 计算 TF → 存入 `novel_parse_chapter_rag`
- 检索：BM25 评分（k1=1.5, b=0.75）→ top-K 段落

**优点**：无外部依赖；索引/检索 < 100ms；可单测验证。
**缺点**：不捕捉语义相似（"武功"和"内力"不匹配）。

### 6.3 M3：向量化升级（3 天）

**改造点**：
1. `novel_parse_chapter_rag` 加 `embedding vector(1536)` 列 + `ivfflat` 索引
2. `RagIndexer` 实现换成 `VectorRagIndexer`（调 embedding API → 存向量）
3. `RagRetriever` 实现换成 `VectorRagRetriever`（cosine 相似度 top-K）
4. **门面 `RagService` 不动**

**embedding 服务**：复用现有 `ai_embedding` 配置（DeepSeek / DashScope / OpenAI 都支持）。

### 6.4 检索 vs 全文策略

| 章节字数 | 处理 | token |
|---|---|---|
| ≤ 8000 | 直接全文喂 LLM | 全章 |
| 8000-30000 | RAG top-5 段落 | ≈ 2500 |
| > 30000 | RAG top-8 + 章节首 2000 + 章节尾 1000 | ≈ 4000 |
| > 100000 | 强制 `truncated=true`，兜底 | ≈ 3000 |

---

## 7. 分片 + 流式 + SSE 进度

### 7.1 流式读取

```java
class StreamingChunkReader {
    private static final int BUFFER_SIZE = 8192;  // 8KB 流式缓冲
    
    Stream<String> lines(InputStream in) {
        Charset cs = detectCharset(in);
        return new BufferedReader(new InputStreamReader(in, cs), 8192).lines();
    }
}
```

**内存保护**：
- 单章 buffer 上限：50KB（约 1.5-2 万字）
- JVM `-Xmx2g` 流式足够（不加载全文到内存）
- 上传文件大小限制：50MB（前端校验 + 后端 MultipartConfig）

### 7.2 分片策略

**没有"分片表"**——章节本身就是 work item。

- 切完约 500-1500 章，每章 1-5KB
- 每章 LLM 调用 = 1 个 work item
- 并行控制：默认串行（避免 LLM 限流），可配置 max-concurrency

### 7.3 SSE 进度推送

**后端**：`SseEmitter` 长连接，单 emitter 对应 1 个 jobId。

**5 类事件**：

```typescript
type ProgressEvent =
  | { type: 'STAGE_START',     stage: ParseStage, total: number, message: string }
  | { type: 'STAGE_PROGRESS',  stage: ParseStage, current: number, total: number, message: string }
  | { type: 'CHAPTER_DONE',    chapterNo: number, outlineId: number, durationMs: number }
  | { type: 'REVIEW_WAIT',     deadline: string /* ISO */, chapters: RawChapter[] }
  | { type: 'ERROR',           stage: ParseStage, message: string, retryable: boolean }
  | { type: 'DONE',            stats: { chapters: number, characters: number, bookOutlineId: number } }
```

**断线恢复**：
- SSE 断了 → 前端 `GET /api/client/parser/{jobId}/status` 拉快照
- 后端从 `novel_parse_log` 表读取最新事件重放

### 7.4 30 秒倒计时实现

```typescript
// 审核页：REVIEW_WAIT 事件触发
const remaining = ref(Math.floor((Date.parse(evt.deadline) - Date.now()) / 1000))
const timer = setInterval(() => {
  remaining.value--
  if (remaining.value <= 0) { clearInterval(timer); autoContinue() }
}, 1000)
// 用户点"确认继续" → clearInterval + POST /confirm
```

---

## 8. 容错策略 + UI 集成

### 8.1 容错矩阵

| 失败类型 | 处理 | 用户感知 |
|---|---|---|
| LLM 429/503（限流） | 指数退避 3 次（1s/2s/4s） | 静默 |
| LLM 输出非 JSON | 重试（同 prompt，附"严格按 JSON 输出"） | 静默 |
| 单章 LLM 失败 3 次 | 标记 `outline_status=FAILED`，继续下一章 | UI 高亮"X 章未生成" |
| 阶段失败率 > 50% | **暂停任务**，弹窗让用户决策 | 必须决策 |
| 切章后 0 章节命中 | 直接报错回退，让用户改正则或换文件 | 立即报错 |
| SSE 连接断开 | 前端重连 + 后端 `/status` 拉快照恢复 | 进度条自动接续 |

### 8.2 一键重试

终态页提供"重试失败项"按钮：
- 重试单个失败章节（重新调 LLM）
- 重试所有失败章节
- 重试阶段（重新跑整阶段，幂等性：跳过已 DONE 的章节）

### 8.3 UI 双入口集成

**入口 A：导航栏独立入口**（主路径）

```
📖 Novel Generator
├── 基础 / 其他 / 5 库（写小说）
└── 📥 导入小说（NEW）              ← 顶级菜单
    └── /novel/import → NovelImportList（任务历史）
```

**入口 B：项目库行操作快捷按钮**

```
项目库列表行：[查看] [编辑] [📥 导入小说（NEW）] [删除]
                                       ↓
                              跳到导入向导，预选 projectId
```

### 8.4 导入向导 4 步流程

```
Step 1: 上传 TXT
        拖拽 / 选择文件 → 显示文件名 + 大小 + 字符集检测
                                          ↓
Step 2: 选择项目
        [下拉选择已有项目] | [📦 帮我创建专用项目]
                                          ↓
Step 3: 切章审核（30s 自动继续 + AI 对话框）
        ┌─────────────────────┬────────────────┐
        │ 章节表格（页签）    │  AI 对话框     │
        │ - 第N章 标题 字数   │  User: 合并3-5 │
        │ - [合并][拆分][调整]│  AI: 已合并    │
        └─────────────────────┴────────────────┘
        [取消] [⏱️ 30s 后自动继续] [✓ 确认继续]
                                          ↓
Step 4: 等待完成
        SSE 进度条 + 阶段日志面板 + 当前操作章节预览
        DONE → 跳转"导入结果"页
```

### 8.5 AI 对话框指令集（阶段③切章审核）

支持自然语言指令：
- "合并第 N-M 章为第 N 章，标题：xxx"
- "把第 N 章从 'XXX' 这句话开始切"
- "删除第 N 章（与第 N+1 重复）"
- "重命名第 N 章：xxx"

底层：调 LLM 把"用户指令 + 当前切章列表" → 返回调整后的切章 JSON。

---

## 9. 测试 + 交付清单

### 9.1 测试数据

| 名称 | 字数 | 用途 |
|---|---|---|
| 短篇.txt | 10 万字 | 单测 + 集成测试（快） |
| 中篇.txt | 100 万字 | 性能 + LLM 限额测试 |
| 长篇.txt | 200 万字 | 压力测试 + 内存稳定性 |

**特殊用例**：超长单章（5 万字）/ 纯对话章（200 字）/ 无章节标记 / 中英混排 / GBK 编码 / BOM / 乱码

### 9.2 测试矩阵

| 类型 | 覆盖 |
|---|---|
| 单元 | 12 种章节正则全命中；BM25 评分正确；字符集检测；RAG 索引/检索 |
| 集成 | 3 本测试书完整跑通；容错路径（模拟 429 / JSON 错 / 超时） |
| 性能 | 200 万字 < 60 分钟（串行）；JVM 堆 < 1GB |
| UI | 4 步向导；30s 倒计时；AI 对话框；SSE 断线重连 |

### 9.3 工时预算（3 迭代拆解）

| 迭代 | 内容 | 工时 |
|---|---|---|
| **M1** | RAG BM25 占位 + 索引/检索 + 表 DDL + 单测 | **4 天** |
| **M2** | 4 阶段流程 + DB + API + UI + SSE + 集成测试 | **7 天** |
| **M3** | 向量化 RAG + embedding + pgvector + 集成测试 | **3 天** |
| **合计** | | **14 天** |

### 9.4 交付清单

**M1**：
- `novel_parse_chapter_rag` DDL + migration
- `BM25RagIndexer` / `BM25RagRetriever` / `RagService` 门面
- 单测（BM25 评分准确性）
- API：`POST /parse/{jobId}/rag/index`、`POST /parse/{jobId}/rag/retrieve`（管理用）

**M2**：
- `novel_parse_job` / `novel_parse_chapter` / `novel_parse_log` / `novel_parse_character` 4 张表 DDL
- `novel_project.type` 字段迁移
- `material` 新增 2 个 type 值（`CHAPTER_OUTLINE` / `BOOK_OUTLINE`）
- 5 个权限码：`novel:my-novel:import` / `:list` / `:cancel` / `:retry` / `:result`
- 后端：`NovelParserService` + 4 阶段 + 12 正则 + 流式读取 + SSE 推送
- 前端：`NovelImportList` / `NovelImportWizard` / `ChapterReviewPanel` / `ParseProgressStreamer`
- 集成测试（3 本书全流程）

**M3**：
- `novel_parse_chapter_rag.embedding` 列迁移 + ivfflat 索引
- `VectorRagIndexer` / `VectorRagRetriever`
- 切换配置：`rag.mode=vector`（BM25 → 向量化）
- 集成测试（200 万字性能验证）

---

## 10. 后续行动

1. **本设计文档评审**：与团队评审（特别是 SSE 推送、容错策略）
2. **启动 M1**：RAG BM25 占位实现（4 天）
3. **建分支**：`feature/novel-parser`（建议用 git worktree 隔离）
4. **M1 → M2 衔接**：M1 完成后先做 RAG 单测集成验证，再启动 M2

---

## 附录 A：关键接口示例

### A.1 任务创建

```http
POST /api/client/parser/parse
Content-Type: multipart/form-data
Authorization: Bearer {client_token}

file: 《凡人修仙传》.txt
projectId: 123       (必填，或传 createProject=true 自动创建)

→ 200 OK
{
  "code": 0,
  "data": {
    "jobId": 456,
    "fileName": "凡人修仙传.txt",
    "fileSize": 4194304,
    "charset": "UTF-8",
    "projectId": 123,
    "projectName": "凡人修仙传（导入）"
  }
}
```

### A.2 SSE 进度订阅

```http
GET /api/client/parser/456/stream
Accept: text/event-stream

→ 200 OK (text/event-stream)
event: STAGE_START
data: {"stage":"SPLIT","total":1,"message":"开始切章"}

event: STAGE_DONE
data: {"stage":"SPLIT","stats":{"chapters":1248,"chars":2000000}}

event: REVIEW_WAIT
data: {"deadline":"2026-08-08T12:00:30Z","chapters":[...]}

event: STAGE_START
data: {"stage":"CHAPTER_OUTLINE","total":1248,"message":"生成章纲"}

event: STAGE_PROGRESS
data: {"stage":"CHAPTER_OUTLINE","current":156,"total":1248,"message":"第 156/1248 章"}

...

event: DONE
data: {"stats":{"chapters":1248,"characters":47,"bookOutlineId":789}}
```

### A.3 终态查询

```http
GET /api/client/parser/456/result

→ 200 OK
{
  "code": 0,
  "data": {
    "job": {...},
    "chapters": [...],       // 每章 + outlineId + 状态
    "characters": [...],     // 人物列表
    "bookOutlineId": 789     // material.id
  }
}
```

---

**文档版本**：v1.0
**最后更新**：2026-08-08
**下次评审**：启动 M1 前