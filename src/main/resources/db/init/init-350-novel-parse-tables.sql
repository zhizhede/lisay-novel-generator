-- ============================================================
--  init-350-novel-parse-tables.sql
--  P4 业务 - 现有小说全方位解析（小说解析 4 阶段流水线）
--
--  范围：现有 TXT 小说导入 → 切章 → 章纲 → 人物 → 全书大纲
--  5 张核心表：
--    ① 解析任务主表     → novel_parse_job
--    ② 切章后的章节记录 → novel_parse_chapter
--    ③ 解析出的人物表   → novel_parse_character
--    ④ 解析日志/事件流  → novel_parse_log
--    ⑤ 章节 RAG 索引表  → novel_parse_chapter_rag
--
--  设计要点：
--    - 全部继承 BaseAuditEntity 6 字段
--    - 全部装 trg_set_update_time 触发器（init-95 自动应用）
--    - partial unique index WHERE deleted=0
--    - JSONB payload 存动态字段（章节 RAG 的 chunk_tokens / 事件的 payload 等）
--    - Snowflake BIGINT 主键（手动赋值，不用 SERIAL/IDENTITY）
--    - 状态字段对齐 NovelConstants.STATUS_* 系列（0=草稿 1=进行中 2=完成 3=暂停 4=失败 5=取消）
--
--  业务价值：
--    - M2 主流程：导入 TXT → 4 阶段流水线 → 存入素材库 + novel_chapter
--    - M3 RAG 升级：chunk_tokens → embedding 向量（pgvector）
--    - 30s 倒计时审核 + AI 对话框的指令以 novel_parse_log 事件流记录，可断线重放
--
--  执行：psql -d novel_generator -f src/main/resources/db/init/init-350-novel-parse-tables.sql
-- ============================================================


-- ------------------------------------------------------------
-- ① 解析任务主表（1 张）
-- ------------------------------------------------------------
-- 用途：一次 TXT 导入 = 一个 novel_parse_job
-- 设计：
--   - project_id 关联项目（解析产出落到哪个项目）
--   - stage + status 双字段：stage=业务阶段（章节切分/章纲/人物/全书大纲），status=任务总状态
--   - progress 0-100 总进度（前端进度条）
--   - current_chapter_index 用于断线续传（任务中断后从这里恢复）
--   - config JSONB 存用户配置（最大章节数 / 超时秒 / 模型选择 / 是否启用 RAG）
--   - result_summary JSONB 存结果摘要（人物总数 / 章纲总数 / 全书大纲是否生成）
CREATE TABLE IF NOT EXISTS novel_parse_job (
    id                      BIGINT PRIMARY KEY,                          -- Snowflake
    project_id              BIGINT NOT NULL,                             -- 关联 novel_project.id
    file_name               VARCHAR(255) NOT NULL,                       -- 原文件名（如 "《凡人修仙传》.txt"）
    file_size               BIGINT NOT NULL,                             -- 文件大小（字节）
    file_encoding           VARCHAR(16) NOT NULL DEFAULT 'UTF-8',        -- 文件编码（UTF-8/GBK/...）
    file_sha256             VARCHAR(64),                                 -- 文件 SHA-256（去重/校验）
    total_chapters          INTEGER,                                     -- 切章总数（动态更新）
    total_characters        INTEGER,                                     -- 估算字数
    stage                   VARCHAR(32) NOT NULL DEFAULT 'PENDING',      -- 业务阶段：PENDING/UPLOADED/CHAPTER_SPLIT/CHAPTER_OUTLINE/CHARACTER_EXTRACT/BOOK_OUTLINE/COMPLETED/FAILED
    status                  SMALLINT NOT NULL DEFAULT 0,                 -- 任务总状态：0=待开始 1=进行中 2=已完成 3=暂停 4=失败 5=已取消
    progress                SMALLINT NOT NULL DEFAULT 0,                 -- 总进度 0-100
    current_stage           VARCHAR(32),                                 -- 当前阶段（断线重放）
    current_chapter_index   INTEGER,                                     -- 当前处理到的章节序号（断线续传）
    error_code              VARCHAR(32),                                 -- 业务错误码（如 NOVEL_PARSE_GENERATION_FAILED）
    error_message           TEXT,                                        -- 错误详情
    config                  JSONB DEFAULT '{}'::jsonb,                   -- 用户配置（maxChapters/timeoutSec/llmModelId/...）
    result_summary          JSONB DEFAULT '{}'::jsonb,                   -- 结果摘要（characterCount/outlineCount/bookOutlineGenerated）

    -- BaseAuditEntity 6 字段
    deleted                 SMALLINT NOT NULL DEFAULT 0,
    version                 BIGINT NOT NULL DEFAULT 0,
    create_time             TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time             TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by              BIGINT,
    updated_by              BIGINT
);

COMMENT ON TABLE novel_parse_job IS '小说解析任务主表 - 一次 TXT 导入 = 一个解析任务';
COMMENT ON COLUMN novel_parse_job.stage IS '业务阶段：PENDING/UPLOADED/CHAPTER_SPLIT/CHAPTER_OUTLINE/CHARACTER_EXTRACT/BOOK_OUTLINE/COMPLETED/FAILED';
COMMENT ON COLUMN novel_parse_job.status IS '任务总状态：0=待开始 1=进行中 2=已完成 3=暂停 4=失败 5=已取消';
COMMENT ON COLUMN novel_parse_job.progress IS '总进度 0-100';
COMMENT ON COLUMN novel_parse_job.current_chapter_index IS '当前处理到的章节序号（断线续传）';
COMMENT ON COLUMN novel_parse_job.config IS '用户配置 JSONB（maxChapters/timeoutSec/llmModelId/enableRag/...）';
COMMENT ON COLUMN novel_parse_job.result_summary IS '结果摘要 JSONB（characterCount/outlineCount/bookOutlineGenerated）';

-- 同一项目下不允许同名解析任务
CREATE UNIQUE INDEX IF NOT EXISTS uk_novel_parse_job_project_file
    ON novel_parse_job(project_id, file_name)
    WHERE deleted = 0;

-- 按项目 + 创建时间查询
CREATE INDEX IF NOT EXISTS idx_novel_parse_job_project_created
    ON novel_parse_job(project_id, create_time DESC)
    WHERE deleted = 0;

-- 按状态查询（找所有"进行中"任务）
CREATE INDEX IF NOT EXISTS idx_novel_parse_job_status
    ON novel_parse_job(status, stage)
    WHERE deleted = 0;


-- ------------------------------------------------------------
-- ② 切章后的章节记录（1 张）
-- ------------------------------------------------------------
-- 用途：流式分片切章后的每一章记录
-- 设计：
--   - chapter_index 全任务唯一（1, 2, 3...），用于排序和断线续传
--   - chapter_content 存正文（精简版，可用于回看 / 章纲上下文）
--   - start_offset/end_offset 字节偏移（用于后续按字节定位）
--   - user_modified 标记用户是否手动调整（合并/拆分/重命名）
--   - outline_status 与 outline_content 独立：切章后等"30s 倒计时" → 用户确认 → 才批量调 LLM 生成章纲
--   - review_status 跟踪用户审核动作（APPROVE/MERGE/SPLIT/RENAME/DELETE）
CREATE TABLE IF NOT EXISTS novel_parse_chapter (
    id                      BIGINT PRIMARY KEY,                          -- Snowflake
    job_id                  BIGINT NOT NULL,                             -- 关联 novel_parse_job.id
    chapter_index           INTEGER NOT NULL,                            -- 章节序号（任务内唯一，从 1 开始）
    chapter_title           VARCHAR(255) NOT NULL,                       -- 章节标题（如 "第一章 少年张三丰"）
    chapter_content         TEXT NOT NULL,                               -- 章节正文（精简版，用于回看）
    char_count              INTEGER NOT NULL,                            -- 字数
    start_offset            BIGINT NOT NULL,                             -- 起始偏移（字节）
    end_offset              BIGINT NOT NULL,                             -- 结束偏移（字节）
    user_modified           SMALLINT NOT NULL DEFAULT 0,                 -- 是否用户手动修改（0=否 1=是）
    outline_status          SMALLINT NOT NULL DEFAULT 0,                 -- 章纲生成状态：0=待生成 1=生成中 2=已完成 3=失败
    outline_content         TEXT,                                        -- 章纲内容（Markdown）
    outline_generated_time  TIMESTAMP,                                   -- 章纲生成完成时间
    outline_error           TEXT,                                        -- 章纲生成失败原因
    review_status           SMALLINT NOT NULL DEFAULT 0,                 -- 审核状态：0=待审核 1=已审核 2=已修改
    review_time             TIMESTAMP,                                   -- 审核时间
    review_action           VARCHAR(32),                                 -- 审核动作：APPROVE/MERGE/SPLIT/RENAME/DELETE
    review_remark           TEXT,                                        -- 审核备注（用户对话内容）

    -- BaseAuditEntity 6 字段
    deleted                 SMALLINT NOT NULL DEFAULT 0,
    version                 BIGINT NOT NULL DEFAULT 0,
    create_time             TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time             TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by              BIGINT,
    updated_by              BIGINT
);

COMMENT ON TABLE novel_parse_chapter IS '小说解析 - 切章后的章节记录（含章纲生成状态 + 审核状态）';
COMMENT ON COLUMN novel_parse_chapter.chapter_index IS '章节序号（任务内唯一，从 1 开始）';
COMMENT ON COLUMN novel_parse_chapter.user_modified IS '是否用户手动修改（合并/拆分/重命名）';
COMMENT ON COLUMN novel_parse_chapter.outline_status IS '章纲生成状态：0=待生成 1=生成中 2=已完成 3=失败';
COMMENT ON COLUMN novel_parse_chapter.review_status IS '审核状态：0=待审核 1=已审核 2=已修改';
COMMENT ON COLUMN novel_parse_chapter.review_action IS '审核动作：APPROVE/MERGE/SPLIT/RENAME/DELETE';

-- 同一任务下章节序号唯一
CREATE UNIQUE INDEX IF NOT EXISTS uk_novel_parse_chapter_job_index
    ON novel_parse_chapter(job_id, chapter_index)
    WHERE deleted = 0;

-- 按任务查章节（排序）
CREATE INDEX IF NOT EXISTS idx_novel_parse_chapter_job_index
    ON novel_parse_chapter(job_id, chapter_index)
    WHERE deleted = 0;

-- 按任务 + 章纲状态查待生成章节
CREATE INDEX IF NOT EXISTS idx_novel_parse_chapter_outline_status
    ON novel_parse_chapter(job_id, outline_status)
    WHERE deleted = 0;


-- ------------------------------------------------------------
-- ③ 解析出的人物表（1 张）
-- ------------------------------------------------------------
-- 用途：LLM 从全文提取出的人物 + 同步到 material 库的关联
-- 设计：
--   - character_name 主名 + character_aliases JSONB 别名数组
--   - appearances JSONB 数组，记录该人物在哪些章节出现 [1, 3, 5, ...]
--   - description 简短描述（1-3 句话）
--   - personality JSONB 性格特征 {"tags":["勇敢","机智"], "depth":"表层/深层"}
--   - importance 重要性等级（0=路人 1=配角 2=主角 3=核心）
--   - material_id 关联同步到 material 表后的素材 id（用于素材库检索）
CREATE TABLE IF NOT EXISTS novel_parse_character (
    id                      BIGINT PRIMARY KEY,                          -- Snowflake
    job_id                  BIGINT NOT NULL,                             -- 关联 novel_parse_job.id
    project_id              BIGINT NOT NULL,                             -- 关联 novel_project.id（冗余便于查询）
    character_name          VARCHAR(128) NOT NULL,                       -- 人物主名
    character_aliases       JSONB DEFAULT '[]'::jsonb,                   -- 别名数组 ["张三", "张公子", ...]
    appearances             JSONB DEFAULT '[]'::jsonb,                   -- 出场章节序号 [1, 3, 5, ...]
    description             TEXT,                                        -- 人物简短描述
    personality             JSONB DEFAULT '{}'::jsonb,                   -- 性格特征
    background              TEXT,                                        -- 人物背景故事
    importance              SMALLINT NOT NULL DEFAULT 0,                 -- 重要性：0=路人 1=配角 2=主角 3=核心
    is_protagonist          SMALLINT NOT NULL DEFAULT 0,                 -- 是否主角（0=否 1=是）
    extraction_status       SMALLINT NOT NULL DEFAULT 0,                 -- 提取状态：0=待提取 1=提取中 2=已完成 3=失败
    extraction_error        TEXT,                                        -- 提取失败原因
    material_id             BIGINT,                                      -- 同步到 material 表后的 id

    -- BaseAuditEntity 6 字段
    deleted                 SMALLINT NOT NULL DEFAULT 0,
    version                 BIGINT NOT NULL DEFAULT 0,
    create_time             TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time             TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by              BIGINT,
    updated_by              BIGINT
);

COMMENT ON TABLE novel_parse_character IS '小说解析 - LLM 提取出的人物表（同步到 material 库后关联 material_id）';
COMMENT ON COLUMN novel_parse_character.character_aliases IS '别名数组 ["张三", "张公子", ...]';
COMMENT ON COLUMN novel_parse_character.appearances IS '出场章节序号 [1, 3, 5, ...]';
COMMENT ON COLUMN novel_parse_character.personality IS '性格特征 JSONB（tags/depth）';
COMMENT ON COLUMN novel_parse_character.importance IS '重要性：0=路人 1=配角 2=主角 3=核心';
COMMENT ON COLUMN novel_parse_character.material_id IS '同步到 material 表后的素材 id';

-- 同一任务下人物名唯一（去重）
CREATE UNIQUE INDEX IF NOT EXISTS uk_novel_parse_character_job_name
    ON novel_parse_character(job_id, character_name)
    WHERE deleted = 0;

-- 按项目查询（项目详情页"人物" Tab）
CREATE INDEX IF NOT EXISTS idx_novel_parse_character_project
    ON novel_parse_character(project_id, importance DESC)
    WHERE deleted = 0;

-- 按任务查询
CREATE INDEX IF NOT EXISTS idx_novel_parse_character_job
    ON novel_parse_character(job_id)
    WHERE deleted = 0;

-- GIN 索引：aliases 用于模糊匹配
CREATE INDEX IF NOT EXISTS idx_novel_parse_character_aliases_gin
    ON novel_parse_character USING GIN (character_aliases);


-- ------------------------------------------------------------
-- ④ 解析日志/事件流（1 张）
-- ------------------------------------------------------------
-- 用途：SSE 事件持久化 + 断线重放 + AI 对话框指令历史
-- 设计：
--   - event_type 事件类型：STAGE_START / STAGE_PROGRESS / CHAPTER_DONE / REVIEW_WAIT / REVIEW_ACTION / ERROR / DONE
--   - chapter_id 关联章节（章节级事件）
--   - payload JSONB 存事件数据
--   - sequence_no 单调递增，用于断线重放时按序号补发
--   - occurred_at 事件实际发生时间（区别于 create_time 的入库时间）
CREATE TABLE IF NOT EXISTS novel_parse_log (
    id                      BIGINT PRIMARY KEY,                          -- Snowflake
    job_id                  BIGINT NOT NULL,                             -- 关联 novel_parse_job.id
    event_type              VARCHAR(32) NOT NULL,                        -- 事件类型：STAGE_START/STAGE_PROGRESS/CHAPTER_DONE/REVIEW_WAIT/REVIEW_ACTION/ERROR/DONE
    chapter_id              BIGINT,                                      -- 关联章节（章节级事件）
    payload                 JSONB DEFAULT '{}'::jsonb,                   -- 事件数据
    sequence_no             BIGINT NOT NULL,                             -- 事件序号（单调递增，断线重放）
    occurred_at             TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP, -- 事件实际发生时间

    -- BaseAuditEntity 6 字段
    deleted                 SMALLINT NOT NULL DEFAULT 0,
    version                 BIGINT NOT NULL DEFAULT 0,
    create_time             TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time             TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by              BIGINT,
    updated_by              BIGINT
);

COMMENT ON TABLE novel_parse_log IS '小说解析 - 事件流日志（SSE 持久化 + 断线重放 + 对话历史）';
COMMENT ON COLUMN novel_parse_log.event_type IS '事件类型：STAGE_START/STAGE_PROGRESS/CHAPTER_DONE/REVIEW_WAIT/REVIEW_ACTION/ERROR/DONE';
COMMENT ON COLUMN novel_parse_log.payload IS '事件数据 JSONB';
COMMENT ON COLUMN novel_parse_log.sequence_no IS '事件序号（单调递增，断线重放）';
COMMENT ON COLUMN novel_parse_log.occurred_at IS '事件实际发生时间';

-- 同一任务下序号唯一
CREATE UNIQUE INDEX IF NOT EXISTS uk_novel_parse_log_job_seq
    ON novel_parse_log(job_id, sequence_no)
    WHERE deleted = 0;

-- 按任务 + 时间查日志（前端事件流展示）
CREATE INDEX IF NOT EXISTS idx_novel_parse_log_job_time
    ON novel_parse_log(job_id, sequence_no)
    WHERE deleted = 0;


-- ------------------------------------------------------------
-- ⑤ 章节 RAG 索引表（1 张）
-- ------------------------------------------------------------
-- 用途：M1 BM25 占位（chunk_tokens JSONB 存分词）→ M3 升级向量（chunk_embedding vector(1024)）
-- 设计：
--   - chunk_index 章节内分片序号
--   - chunk_text 分片文本（用于回看 + 检索命中后回填上下文）
--   - chunk_tokens JSONB 分词结果数组（BM25 term 列表）
--   - char_count / token_count 统计
--   - vector_status 向量状态：0=未向量化 1=BM25 已索引 2=已向量化 3=失败
--   - chunk_embedding BYTEA 占位（M3 切到 pgvector 后改 vector(1024)）
CREATE TABLE IF NOT EXISTS novel_parse_chapter_rag (
    id                      BIGINT PRIMARY KEY,                          -- Snowflake
    job_id                  BIGINT NOT NULL,                             -- 关联 novel_parse_job.id
    chapter_id              BIGINT NOT NULL,                             -- 关联 novel_parse_chapter.id
    chunk_index             INTEGER NOT NULL,                            -- 分片序号（章节内，从 0 开始）
    chunk_text              TEXT NOT NULL,                               -- 分片文本
    chunk_tokens            JSONB DEFAULT '[]'::jsonb,                   -- 分词结果 ["咱家", "是", "猫", ...]
    char_count              INTEGER NOT NULL,                            -- 分片字数
    token_count             INTEGER NOT NULL,                            -- 分词词项数
    vector_status           SMALLINT NOT NULL DEFAULT 0,                 -- 向量状态：0=未索引 1=BM25 已索引 2=已向量化 3=失败
    last_indexed_time       TIMESTAMP,                                   -- 最后一次索引时间

    -- BaseAuditEntity 6 字段
    deleted                 SMALLINT NOT NULL DEFAULT 0,
    version                 BIGINT NOT NULL DEFAULT 0,
    create_time             TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time             TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by              BIGINT,
    updated_by              BIGINT
);

COMMENT ON TABLE novel_parse_chapter_rag IS '小说解析 - 章节 RAG 索引表（M1 BM25 占位 / M3 向量化升级）';
COMMENT ON COLUMN novel_parse_chapter_rag.chunk_index IS '分片序号（章节内，从 0 开始）';
COMMENT ON COLUMN novel_parse_chapter_rag.chunk_tokens IS '分词结果（BM25 term 列表）JSONB';
COMMENT ON COLUMN novel_parse_chapter_rag.vector_status IS '向量状态：0=未索引 1=BM25 已索引 2=已向量化 3=失败';
COMMENT ON COLUMN novel_parse_chapter_rag.chunk_text IS '分片文本（用于回看 + 检索命中后回填上下文）';

-- 同一章节下分片序号唯一
CREATE UNIQUE INDEX IF NOT EXISTS uk_novel_parse_chapter_rag_chapter_chunk
    ON novel_parse_chapter_rag(chapter_id, chunk_index)
    WHERE deleted = 0;

-- 按任务 + 章节查分片
CREATE INDEX IF NOT EXISTS idx_novel_parse_chapter_rag_job_chapter
    ON novel_parse_chapter_rag(job_id, chapter_id)
    WHERE deleted = 0;

-- GIN 索引：chunk_tokens 用于 BM25 检索时的快速过滤（实际 BM25 用内存倒排索引，但 DB 层兜底）
CREATE INDEX IF NOT EXISTS idx_novel_parse_chapter_rag_tokens_gin
    ON novel_parse_chapter_rag USING GIN (chunk_tokens);


-- ============================================================
-- 预置数据：状态机常量文档化（不写入数据，仅注释）
-- ============================================================
-- stage 取值：
--   PENDING              待上传
--   UPLOADED             已上传（文件已落盘，尚未切章）
--   CHAPTER_SPLIT        切章阶段
--   CHAPTER_OUTLINE      章纲生成阶段
--   CHARACTER_EXTRACT    人物提取阶段
--   BOOK_OUTLINE         全书大纲生成阶段
--   COMPLETED            全部完成
--   FAILED               失败
--
-- status 取值（与 NovelConstants.STATUS_* 对齐）：
--   0=PENDING  待开始
--   1=RUNNING  进行中
--   2=DONE     已完成
--   3=PAUSED   暂停
--   4=FAILED   失败
--   5=CANCELED 已取消
--
-- outline_status / review_status / extraction_status 同 status 语义
--
-- importance 取值：
--   0=路人 1=配角 2=主角 3=核心
--
-- vector_status 取值：
--   0=UNINDEXED  未索引
--   1=BM25       BM25 已索引（M1）
--   2=EMBEDDED   已向量化（M3）
--   3=FAILED     失败