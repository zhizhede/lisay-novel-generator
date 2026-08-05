ALTER TABLE novel_character
    ADD COLUMN IF NOT EXISTS character_profile JSONB DEFAULT NULL;

COMMENT ON COLUMN novel_character.character_profile IS 'P4 4 层人设结构化 JSONB';

CREATE INDEX IF NOT EXISTS idx_novel_character_profile_gin
    ON novel_character USING GIN (character_profile jsonb_path_ops) WHERE deleted = 0;