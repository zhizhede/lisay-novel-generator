ALTER TABLE novel_character_relationship
    ADD COLUMN IF NOT EXISTS relation_subtype VARCHAR(32) DEFAULT NULL;

ALTER TABLE novel_character_relationship
    ADD COLUMN IF NOT EXISTS mirror_axis TEXT DEFAULT NULL;

ALTER TABLE novel_character_relationship
    ADD COLUMN IF NOT EXISTS divergence_point TEXT DEFAULT NULL;

ALTER TABLE novel_character_relationship
    ADD COLUMN IF NOT EXISTS private_view TEXT DEFAULT NULL;

ALTER TABLE novel_character_relationship
    ADD COLUMN IF NOT EXISTS public_view TEXT DEFAULT NULL;

COMMENT ON COLUMN novel_character_relationship.relation_subtype IS '关系子类型：STANDARD=常规 / MIRROR=镜像 / COGNITIVE_BIAS=认知偏差';
COMMENT ON COLUMN novel_character_relationship.mirror_axis IS '镜像轴描述';
COMMENT ON COLUMN novel_character_relationship.divergence_point IS '分叉点';
COMMENT ON COLUMN novel_character_relationship.private_view IS 'source 眼中 target 的真实看法';
COMMENT ON COLUMN novel_character_relationship.public_view IS 'source 对外的标准态度';

CREATE INDEX IF NOT EXISTS idx_novel_char_rel_subtype
    ON novel_character_relationship (relation_subtype) WHERE deleted = 0;