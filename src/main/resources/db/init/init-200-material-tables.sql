-- ============================================================
--  init-200-material-tables.sql
--  P3 业务 - 素材库核心表
--
--  范围：6 大功能中的"素材库"+"现有小说全方位解析"+ "半自动生成"
--  4 张核心表：
--    ① 素材分类树    → material_category
--    ② 素材主表      → material
--    ③ 标签          → material_tag
--    ④ 标签多对多    → material_tag_relation
--
--  设计要点：
--    - 全部继承 BaseAuditEntity 6 字段（create_time/update_time/deleted/version/created_by/updated_by）
--    - 全部装 trg_set_update_time 触发器（init-95 已包含 - 自动应用）
--    - partial unique index WHERE deleted=0（code 可复用）
--    - 素材用 type + JSONB payload（不同类型素材自定义字段）
--    - 分类树用 parent_id（物化路径 vs ltree vs 简单 parent_id 选后者，简单优先）
--    - 标签多对多通过 material_tag_relation 关联
--
--  业务价值：
--    - 大纲/细纲/章节/解析 4 大功能都依赖素材库（产出可入库、二次利用）
--    - 标签 + 分类 + 全文搜索 = 素材检索的核心维度
--
--  执行：psql -d novel_generator -f src/main/resources/db/init/init-200-material-tables.sql
-- ============================================================

-- ------------------------------------------------------------
-- ① 素材分类树（1 张）
-- ------------------------------------------------------------
-- 用途：素材的层级分类（人物 / 场景 / 情节 / 伏笔 / 世界观 / 对话 / 金句 / 设定 / 武器 / 法术 / 物品 ...）
-- 设计：parent_id 形成树，root 用 parent_id IS NULL
--       code 全局唯一，跨 parent_id
--       name 同 parent_id 下唯一
CREATE TABLE IF NOT EXISTS material_category (
    id                  BIGINT PRIMARY KEY,                          -- Snowflake
    code                VARCHAR(64) NOT NULL,                       -- 业务 code（CHARACTER/SCENE/PLOT/...）
    name                VARCHAR(128) NOT NULL,                       -- 分类名（人物/场景/...）
    parent_id           BIGINT,                                      -- 父分类 id（NULL=根）
    sort_order          SMALLINT NOT NULL DEFAULT 0,                 -- 同级排序
    icon                VARCHAR(255),                                -- 图标 URL
    description         TEXT,                                        -- 分类描述
    scope_type          SMALLINT NOT NULL DEFAULT 0,                 -- 0=GLOBAL 1=PRIVATE
    owner_user_id       BIGINT,                                      -- 私有分类所有者

    -- BaseAuditEntity 6 字段
    deleted             SMALLINT NOT NULL DEFAULT 0,
    version             BIGINT NOT NULL DEFAULT 0,
    create_time         TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time         TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by          BIGINT,
    updated_by          BIGINT
);

COMMENT ON TABLE material_category IS '素材分类树（按类型 + 层级）';
COMMENT ON COLUMN material_category.code IS '业务 code（CHARACTER/SCENE/PLOT/FORESHADOW/WORLDBUILDING/DIALOGUE/QUOTE/SETTING/...）';
COMMENT ON COLUMN material_category.parent_id IS '父分类 id（NULL=根分类）';
COMMENT ON COLUMN material_category.scope_type IS '0=GLOBAL 系统预置 1=PRIVATE 用户私有';

-- partial unique: 跨父节点的 code 唯一
CREATE UNIQUE INDEX IF NOT EXISTS uk_material_category_scope_owner_code
    ON material_category(scope_type, owner_user_id, code)
    WHERE deleted = 0;

-- partial unique: 同 parent_id 下 name 唯一
CREATE UNIQUE INDEX IF NOT EXISTS uk_material_category_parent_name
    ON material_category(COALESCE(parent_id, 0), scope_type, owner_user_id, name)
    WHERE deleted = 0;

-- 查询优化：按 parent_id 拉子树
CREATE INDEX IF NOT EXISTS idx_material_category_parent
    ON material_category(parent_id)
    WHERE deleted = 0;


-- ------------------------------------------------------------
-- ② 素材主表（1 张）
-- ------------------------------------------------------------
-- 用途：所有素材（人物、场景、情节、伏笔、世界观等）的统一存储
-- 设计：
--   - type + category_id 双重定位（type 快速过滤 + category_id 树定位）
--   - payload JSONB 存类型特有字段（如人物有"性格/能力/背景"，场景有"地点/时间/氛围"）
--   - title 必填（列表/搜索用）
--   - summary 简短描述
--   - content 完整内容（Markdown / JSON 等）
--   - keywords 关键词数组（用于标签之外的快速检索）
--   - source_type + source_ref 来源追溯（来自哪个项目/章节/解析任务）
--   - visibility 可见性（0=PRIVATE 仅自己 1=PROJECT 项目内 2=PUBLIC 公开）
CREATE TABLE IF NOT EXISTS material (
    id                  BIGINT PRIMARY KEY,                          -- Snowflake
    code                VARCHAR(64) NOT NULL,                       -- 业务 code
    title               VARCHAR(255) NOT NULL,                       -- 标题（必填）
    type                VARCHAR(32) NOT NULL,                       -- 素材类型（CHARACTER/SCENE/PLOT/FORESHADOW/WORLDBUILDING/DIALOGUE/QUOTE/SETTING/...）
    category_id         BIGINT,                                      -- 分类 id（关联 material_category）
    summary             VARCHAR(1000),                               -- 简短描述（列表/搜索）
    content             TEXT,                                        -- 完整内容
    payload             JSONB DEFAULT '{}'::jsonb,                  -- 类型特有字段
    keywords            JSONB DEFAULT '[]'::jsonb,                  -- 关键词数组 ["魔法","剑术",...]
    source_type         VARCHAR(32),                                 -- 来源类型（NOVEL_PARSE / MANUAL / AI_GENERATE / IMPORT）
    source_ref          VARCHAR(255),                                -- 来源引用（novel_project.id / chapter.id / 解析任务 id）
    project_id          BIGINT,                                      -- 关联项目（可空 - 通用素材）
    visibility          SMALLINT NOT NULL DEFAULT 0,                 -- 0=PRIVATE 1=PROJECT 2=PUBLIC
    status              SMALLINT NOT NULL DEFAULT 0,                 -- 0=草稿 1=已审核 2=已归档
    use_count           INTEGER NOT NULL DEFAULT 0,                  -- 使用次数（被章节/大纲引用的次数）
    last_used_time      TIMESTAMP,                                   -- 最后使用时间

    -- BaseAuditEntity 6 字段
    deleted             SMALLINT NOT NULL DEFAULT 0,
    version             BIGINT NOT NULL DEFAULT 0,
    create_time         TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time         TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by          BIGINT,
    updated_by          BIGINT
);

COMMENT ON TABLE material IS '素材主表 - 统一存储所有类型素材（人物/场景/情节/伏笔/世界观/对话/金句/设定/...）';
COMMENT ON COLUMN material.type IS '素材类型（CHARACTER/SCENE/PLOT/FORESHADOW/WORLDBUILDING/DIALOGUE/QUOTE/SETTING/...）';
COMMENT ON COLUMN material.payload IS '类型特有字段（JSONB，按 type 动态 schema）';
COMMENT ON COLUMN material.keywords IS '关键词数组（用于快速检索）';
COMMENT ON COLUMN material.source_type IS '来源类型：NOVEL_PARSE 小说解析 / MANUAL 手动创建 / AI_GENERATE AI 生成 / IMPORT 外部导入';
COMMENT ON COLUMN material.source_ref IS '来源引用（project_id / chapter_id / parse_task_id 等）';
COMMENT ON COLUMN material.visibility IS '可见性：0=PRIVATE 仅自己 1=PROJECT 项目内 2=PUBLIC 公开';
COMMENT ON COLUMN material.use_count IS '使用次数（被章节/大纲引用的次数，用于"热门素材"排序）';

-- partial unique: code 跨 scope 唯一
CREATE UNIQUE INDEX IF NOT EXISTS uk_material_scope_owner_type_code
    ON material(visibility, project_id, COALESCE(created_by, 0), type, code)
    WHERE deleted = 0;

-- 查询优化：按 type + project_id
CREATE INDEX IF NOT EXISTS idx_material_type_project
    ON material(type, project_id)
    WHERE deleted = 0;

-- 查询优化：按 category_id
CREATE INDEX IF NOT EXISTS idx_material_category
    ON material(category_id)
    WHERE deleted = 0;

-- 查询优化：按 visibility + project_id（项目内素材列表）
CREATE INDEX IF NOT EXISTS idx_material_visibility_project
    ON material(visibility, project_id, type)
    WHERE deleted = 0;

-- GIN 索引：JSONB 字段（payload/keywords）全文检索
CREATE INDEX IF NOT EXISTS idx_material_payload_gin
    ON material USING GIN (payload);

CREATE INDEX IF NOT EXISTS idx_material_keywords_gin
    ON material USING GIN (keywords);

-- 全文搜索：title + summary
CREATE INDEX IF NOT EXISTS idx_material_title_summary
    ON material USING GIN (to_tsvector('simple', title || ' ' || COALESCE(summary, '')));


-- ------------------------------------------------------------
-- ③ 标签（1 张）
-- ------------------------------------------------------------
-- 用途：素材的标签（如"魔法"、"科幻"、"赛博朋克"）
-- 设计：跨项目可见，按 scope 区分
CREATE TABLE IF NOT EXISTS material_tag (
    id                  BIGINT PRIMARY KEY,                          -- Snowflake
    code                VARCHAR(64) NOT NULL,                       -- 业务 code（英文 slug）
    name                VARCHAR(64) NOT NULL,                       -- 标签名
    color               VARCHAR(16),                                 -- 标签色（#FF0000）
    description         VARCHAR(255),                                -- 描述
    use_count           INTEGER NOT NULL DEFAULT 0,                  -- 标签被使用次数
    scope_type          SMALLINT NOT NULL DEFAULT 0,                 -- 0=GLOBAL 1=PROJECT 2=PRIVATE

    -- BaseAuditEntity 6 字段
    deleted             SMALLINT NOT NULL DEFAULT 0,
    version             BIGINT NOT NULL DEFAULT 0,
    create_time         TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time         TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by          BIGINT,
    updated_by          BIGINT
);

COMMENT ON TABLE material_tag IS '素材标签';
COMMENT ON COLUMN material_tag.scope_type IS '0=GLOBAL 系统标签 1=PROJECT 项目标签 2=PRIVATE 用户私有标签';

CREATE UNIQUE INDEX IF NOT EXISTS uk_material_tag_scope_owner_code
    ON material_tag(scope_type, COALESCE(owner_user_id := created_by, 0), code)
    WHERE deleted = 0;
-- 注：上面 owner_user_id := created_by 是 PG 行表达式技巧，COALESCE 处理 NULL
-- 实际我们用简化版：

DROP INDEX IF EXISTS uk_material_tag_scope_owner_code;
CREATE UNIQUE INDEX IF NOT EXISTS uk_material_tag_scope_owner_code
    ON material_tag(scope_type, COALESCE(created_by, 0), code)
    WHERE deleted = 0;


-- ------------------------------------------------------------
-- ④ 标签-素材多对多（1 张）
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS material_tag_relation (
    id                  BIGINT PRIMARY KEY,                          -- Snowflake
    material_id         BIGINT NOT NULL,                             -- 素材 id
    tag_id              BIGINT NOT NULL,                             -- 标签 id
    sort_order          SMALLINT NOT NULL DEFAULT 0,                 -- 同一素材下标签排序

    -- BaseAuditEntity 6 字段（关联表可简化，但保持一致方便迁移）
    deleted             SMALLINT NOT NULL DEFAULT 0,
    version             BIGINT NOT NULL DEFAULT 0,
    create_time         TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time         TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by          BIGINT,
    updated_by          BIGINT
);

COMMENT ON TABLE material_tag_relation IS '素材-标签多对多关联表';

-- partial unique: 同一素材下同一标签只一条
CREATE UNIQUE INDEX IF NOT EXISTS uk_material_tag_relation_material_tag
    ON material_tag_relation(material_id, tag_id)
    WHERE deleted = 0;

-- 反向查询：按 tag_id 找素材
CREATE INDEX IF NOT EXISTS idx_material_tag_relation_tag
    ON material_tag_relation(tag_id)
    WHERE deleted = 0;


-- ------------------------------------------------------------
-- 预置数据：根分类（业务侧 V1 必做）
-- ------------------------------------------------------------
INSERT INTO material_category (id, code, name, parent_id, sort_order, scope_type, create_time, update_time)
VALUES
    -- 顶层分类（与 6 大功能 + 解析产出对齐）
    (2001001, 'CHARACTER',      '人物',     NULL, 10, 0, NOW(), NOW()),
    (2001002, 'SCENE',          '场景',     NULL, 20, 0, NOW(), NOW()),
    (2001003, 'PLOT',           '情节',     NULL, 30, 0, NOW(), NOW()),
    (2001004, 'FORESHADOW',     '伏笔',     NULL, 40, 0, NOW(), NOW()),
    (2001005, 'WORLDBUILDING',  '世界观',   NULL, 50, 0, NOW(), NOW()),
    (2001006, 'DIALOGUE',       '对话',     NULL, 60, 0, NOW(), NOW()),
    (2001007, 'QUOTE',          '金句',     NULL, 70, 0, NOW(), NOW()),
    (2001008, 'SETTING',        '设定',     NULL, 80, 0, NOW(), NOW()),
    -- 世界观子维度（解析产出用）
    (2001101, 'GEOGRAPHY',      '地理',     2001005, 10, 0, NOW(), NOW()),
    (2001102, 'HISTORY',        '历史',     2001005, 20, 0, NOW(), NOW()),
    (2001103, 'CULTURE',        '文化',     2001005, 30, 0, NOW(), NOW()),
    (2001104, 'POWER_SYSTEM',   '力量体系', 2001005, 40, 0, NOW(), NOW()),
    (2001105, 'TECHNOLOGY',     '科技',     2001005, 50, 0, NOW(), NOW()),
    (2001106, 'RELIGION',       '宗教',     2001005, 60, 0, NOW(), NOW()),
    (2001107, 'LANGUAGE',       '语言',     2001005, 70, 0, NOW(), NOW())
ON CONFLICT (id) DO NOTHING;

-- 预置根标签
INSERT INTO material_tag (id, code, name, color, scope_type, create_time, update_time)
VALUES
    (2002001, 'main-character',   '主角',     '#FF6B6B', 0, NOW(), NOW()),
    (2002002, 'antagonist',       '反派',     '#4ECDC4', 0, NOW(), NOW()),
    (2002003, 'magic',            '魔法',     '#95E1D3', 0, NOW(), NOW()),
    (2002004, 'combat',           '战斗',     '#F38181', 0, NOW(), NOW()),
    (2002005, 'romance',          '爱情',     '#FCE38A', 0, NOW(), NOW()),
    (2002006, 'mystery',          '悬疑',     '#AA96DA', 0, NOW(), NOW()),
    (2002007, 'background',       '背景',     '#6C5CE7', 0, NOW(), NOW()),
    (2002008, 'climax',           '高潮',     '#FD79A8', 0, NOW(), NOW())
ON CONFLICT (id) DO NOTHING;
