-- ============================================================
--  init-100-novel-tables.sql
--  P3 小说业务模块 - 19 张核心表
--
--  范围：业务侧 §15 V1 必做 6 模块
--    ① 项目空间           (1)    → novel_project
--    ② 世界观（7 维度）   (8)    → novel_worldbuilding + 7 子表
--    ③ 角色（M:N 关系）   (3)    → novel_character + relationship + appearance
--    ④ 大纲（卷→章树形）  (3)    → novel_outline + novel_volume + novel_outline_node
--    ⑤ 细纲（场景级 JSON）(1)    → novel_chapter_outline
--    ⑥ 正文（多版本快照）  (2)    → novel_chapter + novel_chapter_version
--    业务审计日志         (1)    → novel_event_log
--
--  设计要点：
--    - 所有表继承 BaseAuditEntity 6 字段（含 @Version 乐观锁）
--    - 所有表装 trg_set_update_time 触发器（init-105）
--    - 所有表 partial unique index WHERE deleted = 0
--    - JSONB 字段加 GIN 索引（key_scenes / characters_mentioned）
--    - 状态字段 SMALLINT（按业务语义：0=草稿 1=生成中 2=已生成 3=已校对 4=已发布 5=生成失败）
--
--  前置：migrate-30-add-version-column.sql 已执行（15 张 sys_*/ai_* 表加 version）
--  前置：BaseAuditEntity 已升级到 6 字段
--  执行：psql -d novel_generator -f src/main/resources/db/init/init-100-novel-tables.sql
-- ============================================================

-- ------------------------------------------------------------
-- ① 项目空间（1 张）
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS novel_project (
    id                  BIGINT PRIMARY KEY,
    code                VARCHAR(64) UNIQUE NOT NULL,
    title               VARCHAR(128) NOT NULL,
    genre               VARCHAR(32),
    style_guide_id      BIGINT,                                -- 关联 ai_skill_definition.code='style-*.v1'
    target_chapter_count INT DEFAULT 0,
    target_word_count   INT DEFAULT 0,
    description         TEXT,
    status              SMALLINT NOT NULL DEFAULT 0,           -- 0=草稿 1=生成中 2=已生成 3=已校对 4=已发布 5=生成失败（业务侧统一，与 NovelConstants 一致）
    create_time         TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    update_time         TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    created_by          BIGINT,
    updated_by          BIGINT,
    deleted             SMALLINT NOT NULL DEFAULT 0,
    version             INT NOT NULL DEFAULT 0
);
COMMENT ON TABLE novel_project IS '小说项目（业务侧 §3 ①）';
COMMENT ON COLUMN novel_project.code IS '项目代码（业务唯一，URL slug 用）';
COMMENT ON COLUMN novel_project.style_guide_id IS '风格指南 ai_skill_definition.id';
COMMENT ON COLUMN novel_project.version IS 'MP 乐观锁（BaseAuditEntity 6 字段）';
CREATE UNIQUE INDEX IF NOT EXISTS uk_novel_project_code_active
    ON novel_project (code) WHERE deleted = 0;
CREATE INDEX IF NOT EXISTS idx_novel_project_status
    ON novel_project (status, create_time DESC);

-- ------------------------------------------------------------
-- ② 世界观（8 张 = 1 总表 + 7 维度子表）
-- ------------------------------------------------------------

-- ②.1 世界观总表（项目级容器，7 维度子表挂在这下面）
CREATE TABLE IF NOT EXISTS novel_worldbuilding (
    id              BIGINT PRIMARY KEY,
    project_id      BIGINT NOT NULL,
    summary         TEXT,                                        -- 世界观一句话摘要（用于大纲生成上下文）
    version_tag     VARCHAR(32) DEFAULT 'v1',                    -- 业务版本号（如 v1/v2/v3）
    status          SMALLINT NOT NULL DEFAULT 0,                 -- 0=草稿 1=已确认 2=已废弃
    create_time     TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    update_time     TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    created_by      BIGINT,
    updated_by      BIGINT,
    deleted         SMALLINT NOT NULL DEFAULT 0,
    version         INT NOT NULL DEFAULT 0
);
COMMENT ON TABLE novel_worldbuilding IS '小说世界观总表（业务侧 §3 ②）';
COMMENT ON COLUMN novel_worldbuilding.version_tag IS '业务版本号（用户在 v1/v2/v3 之间切换）';
CREATE UNIQUE INDEX IF NOT EXISTS uk_novel_worldbuilding_project_version
    ON novel_worldbuilding (project_id, version_tag) WHERE deleted = 0;
CREATE INDEX IF NOT EXISTS idx_novel_worldbuilding_project
    ON novel_worldbuilding (project_id) WHERE deleted = 0;

-- ②.2 时间背景
CREATE TABLE IF NOT EXISTS novel_world_time (
    id              BIGINT PRIMARY KEY,
    project_id      BIGINT NOT NULL,
    worldbuilding_id BIGINT NOT NULL,
    era_name        VARCHAR(128),                                -- 时代名（如"第三纪元"）
    start_year      VARCHAR(64),                                 -- 起始年（如"纪元元年"）
    end_year        VARCHAR(64),                                 -- 结束年
    key_events      JSONB,                                       -- 重大事件 JSONB 数组
    description     TEXT,
    status          SMALLINT NOT NULL DEFAULT 0,
    create_time     TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    update_time     TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    created_by      BIGINT,
    updated_by      BIGINT,
    deleted         SMALLINT NOT NULL DEFAULT 0,
    version         INT NOT NULL DEFAULT 0
);
COMMENT ON TABLE novel_world_time IS '世界观-时间维度（业务侧 §4.1）';
CREATE INDEX IF NOT EXISTS idx_novel_world_time_project
    ON novel_world_time (project_id) WHERE deleted = 0;
CREATE INDEX IF NOT EXISTS idx_novel_world_time_wb
    ON novel_world_time (worldbuilding_id) WHERE deleted = 0;
CREATE INDEX IF NOT EXISTS idx_novel_world_time_key_events_gin
    ON novel_world_time USING GIN (key_events);

-- ②.3 地点设定
CREATE TABLE IF NOT EXISTS novel_world_location (
    id              BIGINT PRIMARY KEY,
    project_id      BIGINT NOT NULL,
    worldbuilding_id BIGINT NOT NULL,
    location_name   VARCHAR(128) NOT NULL,
    location_type   VARCHAR(32),                                 -- 城市/大陆/位面/秘境
    parent_id       BIGINT,                                      -- 自引用（地点树）
    description     TEXT,
    climate         VARCHAR(64),
    population      VARCHAR(64),
    status          SMALLINT NOT NULL DEFAULT 0,
    create_time     TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    update_time     TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    created_by      BIGINT,
    updated_by      BIGINT,
    deleted         SMALLINT NOT NULL DEFAULT 0,
    version         INT NOT NULL DEFAULT 0
);
COMMENT ON TABLE novel_world_location IS '世界观-地点维度（业务侧 §4.1）';
CREATE INDEX IF NOT EXISTS idx_novel_world_location_project
    ON novel_world_location (project_id) WHERE deleted = 0;
CREATE INDEX IF NOT EXISTS idx_novel_world_location_parent
    ON novel_world_location (parent_id) WHERE deleted = 0;

-- ②.4 世界规则
CREATE TABLE IF NOT EXISTS novel_world_rules (
    id              BIGINT PRIMARY KEY,
    project_id      BIGINT NOT NULL,
    worldbuilding_id BIGINT NOT NULL,
    rule_category   VARCHAR(64),                                 -- 物理/魔法/社会/道德
    rule_title      VARCHAR(256) NOT NULL,
    rule_content    TEXT NOT NULL,
    priority        SMALLINT DEFAULT 0,                          -- 规则优先级（高优先级触发一致性检查）
    status          SMALLINT NOT NULL DEFAULT 0,
    create_time     TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    update_time     TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    created_by      BIGINT,
    updated_by      BIGINT,
    deleted         SMALLINT NOT NULL DEFAULT 0,
    version         INT NOT NULL DEFAULT 0
);
COMMENT ON TABLE novel_world_rules IS '世界观-规则维度（业务侧 §4.1）';
CREATE INDEX IF NOT EXISTS idx_novel_world_rules_project
    ON novel_world_rules (project_id) WHERE deleted = 0;
CREATE INDEX IF NOT EXISTS idx_novel_world_rules_category
    ON novel_world_rules (rule_category) WHERE deleted = 0;

-- ②.5 组织/势力
CREATE TABLE IF NOT EXISTS novel_world_organizations (
    id              BIGINT PRIMARY KEY,
    project_id      BIGINT NOT NULL,
    worldbuilding_id BIGINT NOT NULL,
    org_name        VARCHAR(128) NOT NULL,
    org_type        VARCHAR(32),                                 -- 帝国/公会/门派/家族
    leader_name     VARCHAR(64),
    member_count    VARCHAR(64),
    description     TEXT,
    alignment       VARCHAR(16),                                 -- 守序/中立/混乱
    status          SMALLINT NOT NULL DEFAULT 0,
    create_time     TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    update_time     TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    created_by      BIGINT,
    updated_by      BIGINT,
    deleted         SMALLINT NOT NULL DEFAULT 0,
    version         INT NOT NULL DEFAULT 0
);
COMMENT ON TABLE novel_world_organizations IS '世界观-组织势力维度';
CREATE INDEX IF NOT EXISTS idx_novel_world_org_project
    ON novel_world_organizations (project_id) WHERE deleted = 0;

-- ②.6 力量体系
CREATE TABLE IF NOT EXISTS novel_world_power_system (
    id              BIGINT PRIMARY KEY,
    project_id      BIGINT NOT NULL,
    worldbuilding_id BIGINT NOT NULL,
    system_name     VARCHAR(128) NOT NULL,                       -- 如"斗气/魔法/修真"
    tier_definition  JSONB,                                      -- 等级定义 JSONB 数组
    source_rule     TEXT,                                        -- 力量来源
    restrictions    TEXT,                                        -- 限制条件
    description     TEXT,
    status          SMALLINT NOT NULL DEFAULT 0,
    create_time     TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    update_time     TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    created_by      BIGINT,
    updated_by      BIGINT,
    deleted         SMALLINT NOT NULL DEFAULT 0,
    version         INT NOT NULL DEFAULT 0
);
COMMENT ON TABLE novel_world_power_system IS '世界观-力量体系维度';
CREATE INDEX IF NOT EXISTS idx_novel_world_power_project
    ON novel_world_power_system (project_id) WHERE deleted = 0;
CREATE INDEX IF NOT EXISTS idx_novel_world_power_tier_gin
    ON novel_world_power_system USING GIN (tier_definition);

-- ②.7 种族
CREATE TABLE IF NOT EXISTS novel_world_races (
    id              BIGINT PRIMARY KEY,
    project_id      BIGINT NOT NULL,
    worldbuilding_id BIGINT NOT NULL,
    race_name       VARCHAR(128) NOT NULL,
    traits          JSONB,                                      -- 种族特性 JSONB 数组
    lifespan        VARCHAR(64),
    homeland        VARCHAR(128),
    description     TEXT,
    status          SMALLINT NOT NULL DEFAULT 0,
    create_time     TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    update_time     TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    created_by      BIGINT,
    updated_by      BIGINT,
    deleted         SMALLINT NOT NULL DEFAULT 0,
    version         INT NOT NULL DEFAULT 0
);
COMMENT ON TABLE novel_world_races IS '世界观-种族维度';
CREATE INDEX IF NOT EXISTS idx_novel_world_races_project
    ON novel_world_races (project_id) WHERE deleted = 0;
CREATE INDEX IF NOT EXISTS idx_novel_world_races_traits_gin
    ON novel_world_races USING GIN (traits);

-- ②.8 重要物品
CREATE TABLE IF NOT EXISTS novel_world_artifacts (
    id              BIGINT PRIMARY KEY,
    project_id      BIGINT NOT NULL,
    worldbuilding_id BIGINT NOT NULL,
    artifact_name   VARCHAR(128) NOT NULL,
    artifact_type   VARCHAR(32),                                 -- 武器/法器/宝物/典籍
    power_level     SMALLINT,                                    -- 0-10
    current_owner   VARCHAR(128),
    description     TEXT,
    status          SMALLINT NOT NULL DEFAULT 0,
    create_time     TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    update_time     TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    created_by      BIGINT,
    updated_by      BIGINT,
    deleted         SMALLINT NOT NULL DEFAULT 0,
    version         INT NOT NULL DEFAULT 0
);
COMMENT ON TABLE novel_world_artifacts IS '世界观-重要物品维度';
CREATE INDEX IF NOT EXISTS idx_novel_world_artifacts_project
    ON novel_world_artifacts (project_id) WHERE deleted = 0;

-- ------------------------------------------------------------
-- ③ 角色（3 张 = 1 主表 + 1 关系表 + 1 出场表）
-- ------------------------------------------------------------

-- ③.1 角色主表
CREATE TABLE IF NOT EXISTS novel_character (
    id              BIGINT PRIMARY KEY,
    project_id      BIGINT NOT NULL,
    name            VARCHAR(64) NOT NULL,
    nickname        VARCHAR(128),
    character_type  SMALLINT NOT NULL,                           -- 1=主角 2=配角 3=反派 4=工具人
    appearance      TEXT,                                        -- 外貌
    personality     TEXT,                                        -- 性格
    speech_style    TEXT,                                        -- 说话方式
    background      TEXT,                                        -- 背景故事
    motivation      TEXT,                                        -- 动机
    arc_summary     TEXT,                                        -- 成长弧线摘要
    is_alive        SMALLINT NOT NULL DEFAULT 1,                 -- 是否活着（一致性检查用：已死不能出场）
    death_chapter_id BIGINT,                                     -- 死亡章节（如有）
    status          SMALLINT NOT NULL DEFAULT 0,
    create_time     TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    update_time     TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    created_by      BIGINT,
    updated_by      BIGINT,
    deleted         SMALLINT NOT NULL DEFAULT 0,
    version         INT NOT NULL DEFAULT 0
);
COMMENT ON TABLE novel_character IS '角色主表（业务侧 §3 ③）';
COMMENT ON COLUMN novel_character.character_type IS '1=主角 2=配角 3=反派 4=工具人';
COMMENT ON COLUMN novel_character.is_alive IS '0=已死 1=存活，一致性引擎会查这字段';
CREATE UNIQUE INDEX IF NOT EXISTS uk_novel_character_project_name
    ON novel_character (project_id, name) WHERE deleted = 0;
CREATE INDEX IF NOT EXISTS idx_novel_character_project_type
    ON novel_character (project_id, character_type) WHERE deleted = 0;

-- ③.2 角色关系（M:N）
CREATE TABLE IF NOT EXISTS novel_character_relationship (
    id                  BIGINT PRIMARY KEY,
    project_id          BIGINT NOT NULL,
    source_character_id BIGINT NOT NULL,
    target_character_id BIGINT NOT NULL,
    relation_type       VARCHAR(32) NOT NULL,                     -- 朋友/敌人/师徒/亲属/恋人/对手
    relation_strength   SMALLINT,                                -- 关系强度 0-10
    description         TEXT,
    status              SMALLINT NOT NULL DEFAULT 0,
    create_time         TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    update_time         TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    created_by          BIGINT,
    updated_by          BIGINT,
    deleted             SMALLINT NOT NULL DEFAULT 0,
    version             INT NOT NULL DEFAULT 0
);
COMMENT ON TABLE novel_character_relationship IS '角色关系图谱（M:N）';
CREATE UNIQUE INDEX IF NOT EXISTS uk_novel_char_rel_pair_type
    ON novel_character_relationship (source_character_id, target_character_id, relation_type)
    WHERE deleted = 0;
CREATE INDEX IF NOT EXISTS idx_novel_char_rel_target
    ON novel_character_relationship (target_character_id) WHERE deleted = 0;

-- ③.3 角色出场计划（M:N，预生成用）
CREATE TABLE IF NOT EXISTS novel_character_appearance (
    id                  BIGINT PRIMARY KEY,
    project_id          BIGINT NOT NULL,
    character_id        BIGINT NOT NULL,
    chapter_outline_id  BIGINT,                                   -- 出场细纲（业务侧 §4.2 character ↔ chapter_outline）
    chapter_id          BIGINT,                                   -- 出场章节
    role_in_chapter     VARCHAR(32),                              -- POV/配角/提及
    status              SMALLINT NOT NULL DEFAULT 0,
    create_time         TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    update_time         TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    created_by          BIGINT,
    updated_by          BIGINT,
    deleted             SMALLINT NOT NULL DEFAULT 0,
    version             INT NOT NULL DEFAULT 0
);
COMMENT ON TABLE novel_character_appearance IS '角色出场追踪（业务侧 §3 ③ 出场追踪）';
COMMENT ON COLUMN novel_character_appearance.role_in_chapter IS 'POV/配角/提及';
CREATE INDEX IF NOT EXISTS idx_novel_char_appearance_character
    ON novel_character_appearance (character_id) WHERE deleted = 0;
CREATE INDEX IF NOT EXISTS idx_novel_char_appearance_chapter_outline
    ON novel_character_appearance (chapter_outline_id) WHERE deleted = 0;
CREATE INDEX IF NOT EXISTS idx_novel_char_appearance_chapter
    ON novel_character_appearance (chapter_id) WHERE deleted = 0;

-- ------------------------------------------------------------
-- ④ 大纲（3 张 = 1 meta + 1 卷 + 1 情节点）
-- ------------------------------------------------------------

-- ④.1 大纲 meta
CREATE TABLE IF NOT EXISTS novel_outline (
    id              BIGINT PRIMARY KEY,
    project_id      BIGINT NOT NULL,
    title           VARCHAR(256) NOT NULL,                       -- 大纲标题（如"主线大纲"）
    summary         TEXT,                                        -- 大纲总摘要（1-2 段）
    structure_type  VARCHAR(32) DEFAULT 'tree',                   -- tree=卷→章 / flat=平铺
    total_chapters  INT DEFAULT 0,
    total_volumes   INT DEFAULT 0,
    version_tag     VARCHAR(32) DEFAULT 'v1',
    status          SMALLINT NOT NULL DEFAULT 0,                 -- 0=草稿 1=生成中 2=已生成 3=已校对 4=已发布 5=生成失败
    error_message   TEXT,                                        -- 生成失败错误信息（status=5 时填）
    create_time     TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    update_time     TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    created_by      BIGINT,
    updated_by      BIGINT,
    deleted         SMALLINT NOT NULL DEFAULT 0,
    version         INT NOT NULL DEFAULT 0
);
COMMENT ON TABLE novel_outline IS '大纲 meta（业务侧 §3 ④）';
COMMENT ON COLUMN novel_outline.structure_type IS 'tree=卷→章 / flat=平铺';
COMMENT ON COLUMN novel_outline.error_message IS 'status=5 时填生成失败的错误信息';
CREATE INDEX IF NOT EXISTS idx_novel_outline_project_status
    ON novel_outline (project_id, status) WHERE deleted = 0;

-- ④.2 卷（大纲树形结构的中间层）
CREATE TABLE IF NOT EXISTS novel_volume (
    id              BIGINT PRIMARY KEY,
    project_id      BIGINT NOT NULL,
    outline_id      BIGINT NOT NULL,
    volume_no       INT NOT NULL,                                -- 卷号（从 1 开始）
    title           VARCHAR(256) NOT NULL,
    description     TEXT,                                        -- 卷简介
    chapter_start   INT,                                         -- 起始章节号
    chapter_end     INT,                                         -- 结束章节号
    main_plot       TEXT,                                        -- 卷主线
    status          SMALLINT NOT NULL DEFAULT 0,
    create_time     TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    update_time     TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    created_by      BIGINT,
    updated_by      BIGINT,
    deleted         SMALLINT NOT NULL DEFAULT 0,
    version         INT NOT NULL DEFAULT 0
);
COMMENT ON TABLE novel_volume IS '大纲-卷（业务侧 §4.1 volumes[]）';
CREATE UNIQUE INDEX IF NOT EXISTS uk_novel_volume_outline_no
    ON novel_volume (outline_id, volume_no) WHERE deleted = 0;
CREATE INDEX IF NOT EXISTS idx_novel_volume_project
    ON novel_volume (project_id) WHERE deleted = 0;

-- ④.3 情节点（贯穿大纲的关键事件）
CREATE TABLE IF NOT EXISTS novel_outline_node (
    id              BIGINT PRIMARY KEY,
    project_id      BIGINT NOT NULL,
    outline_id      BIGINT NOT NULL,
    volume_id       BIGINT,                                      -- 所属卷（可空，全局情节点）
    node_order      INT NOT NULL,                                -- 情节点顺序
    title           VARCHAR(256) NOT NULL,
    node_type       VARCHAR(32),                                 -- 起/承/转/合/高潮/伏笔
    description     TEXT,
    expected_chapter INT,                                        -- 预期所在章节
    status          SMALLINT NOT NULL DEFAULT 0,
    create_time     TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    update_time     TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    created_by      BIGINT,
    updated_by      BIGINT,
    deleted         SMALLINT NOT NULL DEFAULT 0,
    version         INT NOT NULL DEFAULT 0
);
COMMENT ON TABLE novel_outline_node IS '大纲-情节点（业务侧 §4.1 plot_points[]）';
CREATE INDEX IF NOT EXISTS idx_novel_outline_node_outline
    ON novel_outline_node (outline_id, node_order) WHERE deleted = 0;
CREATE INDEX IF NOT EXISTS idx_novel_outline_node_volume
    ON novel_outline_node (volume_id) WHERE deleted = 0;

-- ------------------------------------------------------------
-- ⑤ 细纲（1 张，场景级 JSON）
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS novel_chapter_outline (
    id                  BIGINT PRIMARY KEY,
    project_id          BIGINT NOT NULL,
    outline_id          BIGINT NOT NULL,
    volume_id           BIGINT,                                  -- 所属卷
    chapter_no          INT NOT NULL,                            -- 章节号（项目内全局唯一）
    title               VARCHAR(256) NOT NULL,
    summary             TEXT,                                    -- 一句话摘要
    conflict            TEXT,                                    -- 冲突点
    emotion_arc         VARCHAR(256),                            -- 情感弧线（如"平静→紧张→爆发→释然"）
    key_scenes          JSONB,                                   -- 关键场景 JSONB 数组 [{scene, location, characters, action, transition}]
    characters_mentioned JSONB,                                  -- 出场角色 ID 列表 [1, 5, 8]
    pov_character_id    BIGINT,                                  -- POV 角色
    word_count_target   INT,                                     -- 目标字数
    version_tag         VARCHAR(32) DEFAULT 'v1',
    status              SMALLINT NOT NULL DEFAULT 0,             -- 0=草稿 1=生成中 2=已生成 3=已校对 4=已发布 5=生成失败
    error_message       TEXT,
    create_time         TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    update_time         TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    created_by          BIGINT,
    updated_by          BIGINT,
    deleted             SMALLINT NOT NULL DEFAULT 0,
    version             INT NOT NULL DEFAULT 0
);
COMMENT ON TABLE novel_chapter_outline IS '章节细纲（业务侧 §3 ⑤，场景级 JSON）';
COMMENT ON COLUMN novel_chapter_outline.key_scenes IS '关键场景 JSONB 数组';
COMMENT ON COLUMN novel_chapter_outline.characters_mentioned IS '出场角色 ID 列表';
COMMENT ON COLUMN novel_chapter_outline.emotion_arc IS '情感弧线字符串';
CREATE UNIQUE INDEX IF NOT EXISTS uk_novel_chapter_outline_project_no_version
    ON novel_chapter_outline (project_id, chapter_no, version_tag) WHERE deleted = 0;
CREATE INDEX IF NOT EXISTS idx_novel_chapter_outline_project_status
    ON novel_chapter_outline (project_id, status) WHERE deleted = 0;
CREATE INDEX IF NOT EXISTS idx_novel_chapter_outline_volume
    ON novel_chapter_outline (volume_id, chapter_no) WHERE deleted = 0;
CREATE INDEX IF NOT EXISTS idx_novel_chapter_outline_key_scenes_gin
    ON novel_chapter_outline USING GIN (key_scenes);
CREATE INDEX IF NOT EXISTS idx_novel_chapter_outline_chars_gin
    ON novel_chapter_outline USING GIN (characters_mentioned);

-- ------------------------------------------------------------
-- ⑥ 正文（2 张 = 1 章节主表 + 1 章节版本快照）
-- ------------------------------------------------------------

-- ⑥.1 章节主表（指向当前版本）
CREATE TABLE IF NOT EXISTS novel_chapter (
    id                  BIGINT PRIMARY KEY,
    project_id          BIGINT NOT NULL,
    volume_id           BIGINT,
    chapter_outline_id  BIGINT NOT NULL,
    chapter_no          INT NOT NULL,
    title               VARCHAR(256) NOT NULL,
    content             TEXT,                                    -- 当前生效正文（指向 current_version_id 的快照内容）
    word_count          INT DEFAULT 0,
    current_version_id  BIGINT,                                  -- 当前生效的版本快照 ID
    current_version_tag VARCHAR(32),                             -- 当前生效版本号（如 v1/v2/v3）
    status              SMALLINT NOT NULL DEFAULT 0,             -- 0=草稿 1=生成中 2=已生成 3=已校对 4=已发布 5=生成失败
    error_message       TEXT,
    create_time         TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    update_time         TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    created_by          BIGINT,
    updated_by          BIGINT,
    deleted             SMALLINT NOT NULL DEFAULT 0,
    version             INT NOT NULL DEFAULT 0
);
COMMENT ON TABLE novel_chapter IS '章节正文（业务侧 §3 ⑥）';
COMMENT ON COLUMN novel_chapter.content IS '当前生效正文（冗余 current_version 的快照内容，便于快速读取）';
COMMENT ON COLUMN novel_chapter.current_version_id IS '指向 novel_chapter_version.id';
COMMENT ON COLUMN novel_chapter.current_version_tag IS '当前生效版本号';
COMMENT ON COLUMN novel_chapter.status IS '0=草稿 1=生成中 2=已生成 3=已校对 4=已发布 5=生成失败';
CREATE UNIQUE INDEX IF NOT EXISTS uk_novel_chapter_project_no
    ON novel_chapter (project_id, chapter_no) WHERE deleted = 0;
CREATE INDEX IF NOT EXISTS idx_novel_chapter_outline
    ON novel_chapter (chapter_outline_id) WHERE deleted = 0;
CREATE INDEX IF NOT EXISTS idx_novel_chapter_project_status
    ON novel_chapter (project_id, status) WHERE deleted = 0;

-- ⑥.2 章节版本快照（业务侧 §7.2 多版本）
CREATE TABLE IF NOT EXISTS novel_chapter_version (
    id              BIGINT PRIMARY KEY,
    chapter_id      BIGINT NOT NULL,
    project_id      BIGINT NOT NULL,
    version_tag     VARCHAR(32) NOT NULL,                        -- v1/v2/v3
    content         TEXT NOT NULL,                               -- 快照内容
    word_count      INT NOT NULL DEFAULT 0,
    is_user_edited  SMALLINT NOT NULL DEFAULT 0,                -- 0=AI 生成 1=用户编辑
    model_code      VARCHAR(64),                                 -- 生成时使用的模型（如 'MiniMax-Text-01'）
    generation_params JSONB,                                     -- 生成参数（temperature/tokens/max_loop）
    user_feedback   TEXT,                                        -- 用户反馈（重生成原因）
    status          SMALLINT NOT NULL DEFAULT 0,                 -- 0=快照 1=已应用 2=已废弃
    create_time     TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    update_time     TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    created_by      BIGINT,
    updated_by      BIGINT,
    deleted         SMALLINT NOT NULL DEFAULT 0,
    version         INT NOT NULL DEFAULT 0
);
COMMENT ON TABLE novel_chapter_version IS '章节版本快照（业务侧 §7.2 多版本）';
COMMENT ON COLUMN novel_chapter_version.is_user_edited IS '0=AI 生成 1=用户编辑（业务侧 §7.2 AI/用户 两类版本）';
COMMENT ON COLUMN novel_chapter_version.generation_params IS '生成参数 JSONB（temperature/tokens/max_loop）';
COMMENT ON COLUMN novel_chapter_version.user_feedback IS '用户反馈，用于驱动重生成';
CREATE UNIQUE INDEX IF NOT EXISTS uk_novel_chapter_version_chapter_tag
    ON novel_chapter_version (chapter_id, version_tag) WHERE deleted = 0;
CREATE INDEX IF NOT EXISTS idx_novel_chapter_version_chapter_status
    ON novel_chapter_version (chapter_id, status) WHERE deleted = 0;

-- ------------------------------------------------------------
-- ⑦ 业务审计日志（1 张，与 ai_audit_log 互补）
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS novel_event_log (
    id              BIGINT PRIMARY KEY,
    project_id      BIGINT,                                       -- 可空：某些业务事件（如 SYSTEM 级）不绑定具体项目
    event_type      VARCHAR(64) NOT NULL,                        -- PROJECT_CREATED / OUTLINE_GENERATED / CHAPTER_PUBLISHED ...
    entity_type     VARCHAR(64) NOT NULL,                        -- novel_project / novel_chapter / ...
    entity_id       BIGINT,
    actor_user_id   BIGINT,                                      -- 操作人
    actor_user_type VARCHAR(16),                                 -- ADMIN/CLIENT/SYSTEM
    event_payload   TEXT,                                        -- 事件详情 JSON 字符串（V1 阶段全段存，V2 补 JsonbTypeHandler 时升级 JSONB）
    remark          VARCHAR(512),
    trace_id        VARCHAR(32) NOT NULL DEFAULT '',              -- [P3-now 2026-08-15] 链路追踪 ID；空串=无追踪（老数据 / 非 HTTP 调用）
    create_time     TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    update_time     TIMESTAMPTZ NOT NULL DEFAULT NOW(),           -- 业务侧统一规范（继承 BaseAuditEntity 6 字段）
    created_by      BIGINT,                                      -- 业务侧统一规范
    updated_by      BIGINT,
    deleted         SMALLINT NOT NULL DEFAULT 0,                 -- 业务日志只增不改，但保留删除字段
    version         INT NOT NULL DEFAULT 0                       -- 业务侧统一规范（继承 BaseAuditEntity 6 字段：乐观锁）
);
-- 幂等补全（旧表已存在但缺字段的，ADD COLUMN IF NOT EXISTS 不会失败）
ALTER TABLE novel_event_log ADD COLUMN IF NOT EXISTS update_time TIMESTAMPTZ NOT NULL DEFAULT NOW();
ALTER TABLE novel_event_log ADD COLUMN IF NOT EXISTS created_by BIGINT;
ALTER TABLE novel_event_log ADD COLUMN IF NOT EXISTS version INT NOT NULL DEFAULT 0;
-- [P3-now 2026-08-15] trace_id 幂等补全（与上同模式）
ALTER TABLE novel_event_log ADD COLUMN IF NOT EXISTS trace_id VARCHAR(32) NOT NULL DEFAULT '';
-- [P3-now 2026-08-15] trace_id partial index：WHERE trace_id <> '' 排除空串，节省索引体积
CREATE INDEX IF NOT EXISTS idx_novel_event_log_trace_id ON novel_event_log (trace_id) WHERE trace_id <> '';
-- 幂等改 JSONB → TEXT（V1 阶段不查 event_payload 内部，V2 补 JsonbTypeHandler 时升级）
DO $$ BEGIN
    IF (SELECT data_type FROM information_schema.columns WHERE table_name='novel_event_log' AND column_name='event_payload') = 'jsonb' THEN
        ALTER TABLE novel_event_log ALTER COLUMN event_payload TYPE TEXT USING event_payload::TEXT;
    END IF;
END $$;
-- 删 GIN 索引（GIN 不支持 TEXT）
DROP INDEX IF EXISTS idx_novel_event_log_payload_gin;
COMMENT ON TABLE novel_event_log IS '业务事件审计日志（与 ai_audit_log 互补：业务事件 vs AI 调用）';
COMMENT ON COLUMN novel_event_log.event_type IS 'PROJECT_CREATED / OUTLINE_GENERATED / CHAPTER_PUBLISHED 等';
COMMENT ON COLUMN novel_event_log.actor_user_type IS 'ADMIN/CLIENT/SYSTEM';
COMMENT ON COLUMN novel_event_log.event_payload IS '事件详情 JSON 字符串（V1 全段存，V2 升级 JSONB）';
CREATE INDEX IF NOT EXISTS idx_novel_event_log_project_type
    ON novel_event_log (project_id, event_type, create_time DESC);
CREATE INDEX IF NOT EXISTS idx_novel_event_log_entity
    ON novel_event_log (entity_type, entity_id);

-- ------------------------------------------------------------
-- §总览：19 张表 + 字段命名规范
-- ------------------------------------------------------------
-- 1. novel_project               (1)  ← 业务侧 §3 ① 项目空间
-- 2. novel_worldbuilding         (2)  ← 业务侧 §3 ② 世界观总表
-- 3. novel_world_time            (3)  ← ② 维度 1/7
-- 4. novel_world_location       (4)  ← ② 维度 2/7
-- 5. novel_world_rules           (5)  ← ② 维度 3/7
-- 6. novel_world_organizations   (6)  ← ② 维度 4/7
-- 7. novel_world_power_system    (7)  ← ② 维度 5/7
-- 8. novel_world_races           (8)  ← ② 维度 6/7
-- 9. novel_world_artifacts       (9)  ← ② 维度 7/7
-- 10. novel_character            (10) ← 业务侧 §3 ③ 角色主表
-- 11. novel_character_relationship (11) ← ③ M:N 关系
-- 12. novel_character_appearance (12) ← ③ M:N 出场
-- 13. novel_outline              (13) ← 业务侧 §3 ④ 大纲 meta
-- 14. novel_volume               (14) ← ④ 卷
-- 15. novel_outline_node         (15) ← ④ 情节点
-- 16. novel_chapter_outline      (16) ← 业务侧 §3 ⑤ 细纲
-- 17. novel_chapter              (17) ← 业务侧 §3 ⑥ 正文主表
-- 18. novel_chapter_version      (18) ← ⑥ 版本快照
-- 19. novel_event_log            (19) ← 业务审计日志
-- ============================================================