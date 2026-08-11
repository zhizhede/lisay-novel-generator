-- ============================================================
--  init-202-material-relation-tables.sql
--  P5 业务 - 素材关联表（material ↔ outline / chapter_outline / chapter）
--
--  范围：小说"接力式"生成链路 - 素材沿生成链路自动挂载 + 上下文继承
--  1 张表：
--    ① 素材关联表 → material_relation
--
--  设计要点：
--    - 继承 BaseAuditEntity 6 字段（create_time/update_time/deleted/version/created_by/updated_by）
--    - 全部装 trg_set_update_time 触发器（init-95 已包含 - 自动应用）
--    - partial unique index WHERE deleted=0（同一素材对同一 target 唯一）
--    - target_type VARCHAR(32) 预留扩展：OUTLINE / CHAPTER_OUTLINE / CHAPTER / VOLUME
--    - role VARCHAR(32) 预留 P2 语义标注：REFERENCE / FORESHADOW / INSPIRATION
--    - source_type VARCHAR(32) 区分 AI 自动挂载 vs 用户手动挂载：GENERATED / MANUAL
--    - 反向索引：(target_type, target_id) 用于 SPI L4 素材上下文查询
--    - 反向索引：(material_id) 用于查询素材被哪些 target 引用
--
--  业务价值：
--    - 大纲/细纲/章节生成完成时自动挂载全部素材（用户后续可在 UI 上解挂）
--    - 章节生成时 SPI L4 拉取素材上下文（直接挂载 + 沿 outline_id 继承 + 沿 chapter_outline_id 继承）
--    - 用户解挂 API：POST /material-relation/delete 按 relation_id 单删
--
--  执行：psql -d novel_generator -f src/main/resources/db/init/init-202-material-relation-tables.sql
-- ============================================================

DO $$ BEGIN RAISE NOTICE 'init-202 素材关联表 start'; END $$;

-- ------------------------------------------------------------
-- ① 素材关联表（1 张）
-- ------------------------------------------------------------
-- 用途：素材与生成结果（大纲/细纲/章节）的多对多关联
-- 设计：
--   - material_id + target_type + target_id 三元组定位一个挂载点
--   - role 字段预留语义标注（P2 用于伏笔/灵感等分类）
--   - source_type 区分 AI 自动挂载（GENERATED）与用户手动挂载（MANUAL）
--   - sort_order 用于 SPI L4 渲染排序（同 target 下）
-- 主键自增序列（与 MyBatis-Plus useGeneratedKeys="true" keyProperty="id" 配合）
CREATE SEQUENCE IF NOT EXISTS material_relation_id_seq START 1000 INCREMENT 1;

CREATE TABLE IF NOT EXISTS material_relation (
    id                  BIGINT PRIMARY KEY DEFAULT nextval('material_relation_id_seq'),  -- 主键
    material_id         BIGINT NOT NULL,                             -- 素材 id（关联 material.id）
    target_type         VARCHAR(32) NOT NULL,                       -- 目标实体类型：OUTLINE/CHAPTER_OUTLINE/CHAPTER/VOLUME
    target_id           BIGINT NOT NULL,                             -- 目标实体 id（大纲/细纲/章节/卷 id）
    role                VARCHAR(32) NOT NULL DEFAULT 'REFERENCE',   -- 语义角色：REFERENCE(参考)/FORESHADOW(伏笔)/INSPIRATION(灵感)
    source_type         VARCHAR(32) NOT NULL DEFAULT 'GENERATED',   -- 挂载来源：GENERATED(AI 自动)/MANUAL(用户手动)
    sort_order          SMALLINT NOT NULL DEFAULT 0,                 -- 同 target 下排序权重（0-255）

    -- BaseAuditEntity 6 字段
    deleted             SMALLINT NOT NULL DEFAULT 0,
    version             BIGINT NOT NULL DEFAULT 0,
    create_time         TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    update_time         TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    created_by          BIGINT,
    updated_by          BIGINT
);

COMMENT ON TABLE material_relation IS '素材关联表 - 素材与生成结果（大纲/细纲/章节）的多对多关联';
COMMENT ON COLUMN material_relation.material_id IS '素材 id（关联 material.id）';
COMMENT ON COLUMN material_relation.target_type IS '目标实体类型：OUTLINE 大纲 / CHAPTER_OUTLINE 细纲 / CHAPTER 章节正文 / VOLUME 卷（P2 预留）';
COMMENT ON COLUMN material_relation.target_id IS '目标实体 id（大纲/细纲/章节/卷 id）';
COMMENT ON COLUMN material_relation.role IS '语义角色：REFERENCE 参考 / FORESHADOW 伏笔 / INSPIRATION 灵感（P2 扩展）';
COMMENT ON COLUMN material_relation.source_type IS '挂载来源：GENERATED AI 自动挂载（生成完成时触发） / MANUAL 用户手动挂载';
COMMENT ON COLUMN material_relation.sort_order IS '同 target 下排序权重（SPI L4 渲染按 sort_order ASC, create_time ASC 排序）';

-- partial unique: 同一素材对同一 target 只挂一次（避免重复）
CREATE UNIQUE INDEX IF NOT EXISTS uk_material_relation_material_target
    ON material_relation(material_id, target_type, target_id)
    WHERE deleted = 0;

-- 反向查询：按 target 拉素材（SPI L4 直接挂载查询、沿继承链查询）
CREATE INDEX IF NOT EXISTS idx_material_relation_target
    ON material_relation(target_type, target_id, sort_order)
    WHERE deleted = 0;

-- 反向查询：按素材查被哪些 target 引用（"哪些章节用了这个素材"）
CREATE INDEX IF NOT EXISTS idx_material_relation_material
    ON material_relation(material_id)
    WHERE deleted = 0;

-- 按 source_type 过滤（"哪些是 AI 自动挂载"）
CREATE INDEX IF NOT EXISTS idx_material_relation_source_type
    ON material_relation(target_type, target_id, source_type)
    WHERE deleted = 0;

-- ------------------------------------------------------------
-- 预置数据：示例挂载（用于 E2E 测试基线）
-- ------------------------------------------------------------
-- 不预置任何业务数据（关联是运行时生成的，DDL 只保证表结构可用）
-- E2E 测试在 NovelRelayFlowE2ETest 内通过 API 流程自动产生数据

DO $$ BEGIN RAISE NOTICE 'init-202 素材关联表 OK（material_relation 1 张表 + 4 个 index）'; END $$;

-- ============================================================
--  统计：
--    表：material_relation（1 张）
--    索引：4 个（uk 1 + idx 3）
--    字段：13 个（业务 6 + 审计 6 + 主键 1）
--    状态：未预置业务数据（运行时自动生成）
-- ============================================================