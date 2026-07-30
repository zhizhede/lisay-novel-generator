-- init-201-material-table-fix.sql
-- 补建 material 主表（init-200 因中途 syntax error 没建到）

CREATE TABLE IF NOT EXISTS material (
    id                  BIGINT PRIMARY KEY,
    code                VARCHAR(64) NOT NULL,
    title               VARCHAR(255) NOT NULL,
    type                VARCHAR(32) NOT NULL,
    category_id         BIGINT,
    summary             VARCHAR(1000),
    content             TEXT,
    payload             JSONB DEFAULT '{}'::jsonb,
    keywords            JSONB DEFAULT '[]'::jsonb,
    source_type         VARCHAR(32),
    source_ref          VARCHAR(255),
    project_id          BIGINT,
    visibility          SMALLINT NOT NULL DEFAULT 0,
    status              SMALLINT NOT NULL DEFAULT 0,
    use_count           INTEGER NOT NULL DEFAULT 0,
    last_used_time      TIMESTAMP,

    -- BaseAuditEntity 6 字段
    deleted             SMALLINT NOT NULL DEFAULT 0,
    version             BIGINT NOT NULL DEFAULT 0,
    create_time         TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time         TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by          BIGINT,
    updated_by          BIGINT
);

COMMENT ON TABLE material IS '素材主表 - 统一存储所有类型素材';
COMMENT ON COLUMN material.type IS '素材类型（CHARACTER/SCENE/PLOT/FORESHADOW/WORLDBUILDING/DIALOGUE/QUOTE/SETTING/...）';
COMMENT ON COLUMN material.payload IS '类型特有字段（JSONB）';
COMMENT ON COLUMN material.keywords IS '关键词数组';
COMMENT ON COLUMN material.visibility IS '0=PRIVATE 1=PROJECT 2=PUBLIC';
COMMENT ON COLUMN material.source_type IS '来源类型：NOVEL_PARSE / MANUAL / AI_GENERATE / IMPORT';

-- partial unique: 跨 scope + type + code 唯一
CREATE UNIQUE INDEX IF NOT EXISTS uk_material_scope_owner_type_code
    ON material(visibility, COALESCE(project_id, 0), COALESCE(created_by, 0), type, code)
    WHERE deleted = 0;

-- 按 type + project_id 查询
CREATE INDEX IF NOT EXISTS idx_material_type_project
    ON material(type, project_id)
    WHERE deleted = 0;

-- 按 category_id 查询
CREATE INDEX IF NOT EXISTS idx_material_category
    ON material(category_id)
    WHERE deleted = 0;

-- 按 visibility + project_id 查询
CREATE INDEX IF NOT EXISTS idx_material_visibility_project
    ON material(visibility, project_id, type)
    WHERE deleted = 0;

-- GIN 索引：JSONB
CREATE INDEX IF NOT EXISTS idx_material_payload_gin
    ON material USING GIN (payload);

CREATE INDEX IF NOT EXISTS idx_material_keywords_gin
    ON material USING GIN (keywords);

-- 全文搜索
CREATE INDEX IF NOT EXISTS idx_material_title_summary
    ON material USING GIN (to_tsvector('simple', title || ' ' || COALESCE(summary, '')));

-- 修复 material_tag 的 index（之前误用 := 语法）
DROP INDEX IF EXISTS uk_material_tag_scope_owner_code;
CREATE UNIQUE INDEX IF NOT EXISTS uk_material_tag_scope_owner_code
    ON material_tag(scope_type, COALESCE(created_by, 0), code)
    WHERE deleted = 0;
