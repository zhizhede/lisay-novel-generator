-- ============================================================
-- 接力式生成链路 E2E 测试 fixture（@Sql BEFORE_TEST_METHOD）
-- ============================================================
-- 准备数据：
--   1. 项目（id=9999，用固定 id 避免 BIGSERIAL 不确定）
--   2. 3 条素材：CHARACTER + SCENE + FORESHADOW（id=9001/9002/9003）
--   3. 大纲 + 细纲 + 章节（id=8001/7001/6001）
--
-- 验证流程：
--   attachAllByProject → 验证 material_relation 新增 3 条
--   listForChapterWithInheritance → 验证素材按类型优先级排序
-- ============================================================

-- 项目（id 固定为 9999，deleted=0，status=0 草稿）
INSERT INTO novel_project (
    id, code, title, genre, description, status, version,
    create_time, update_time, created_by, updated_by, deleted
) VALUES (
    9999, 'relay-e2e-project', '接力式生成 E2E 测试项目', '奇幻',
    '验证素材 → 大纲 → 细纲 → 正文链路',
    0, 0,
    NOW(), NOW(), 1, 1, 0
);

-- 3 条素材（id 固定为 9001/9002/9003）
-- status=2 已生成 / deleted=0
INSERT INTO material (
    id, project_id, code, type, title, summary, content, payload,
    keywords, status, version, deleted, visibility, use_count,
    create_time, update_time, created_by, updated_by
) VALUES
(9001, 9999, 'relay-char-1', 'CHARACTER', '林萧',
 '林萧的 4 层结构卡概要',
 '林萧的详细人设内容',
 '{"externalImpression":{"generalDemeanor":"永远冷静的旁观者","constraints":["禁止暴露真情"]},"innerCore":{"ultimateFear":"被否定自我价值","ultimateDesire":"被毫无保留认可","selfIdentityMechanism":"把悲伤藏在玩笑里"},"behaviorRules":{"defaultBehavior":"先观察再回应","triggerConditions":["被忽视","被否定"],"triggeredResponse":"自我怀疑然后加倍讨好"},"detailPool":{"mandatoryLinkedDetails":["左手总插口袋","说话结巴"]},"writingProhibitions":["禁止一次性彻底放下","禁止彻底黑化","禁止脸谱化"]}'::jsonb,
 '[]'::jsonb, 2, 0, 0, 0, 0,
 NOW(), NOW(), 1, 1),

(9002, 9999, 'relay-scene-1', 'SCENE', '雨中咖啡馆',
 '氛围忧郁的相遇场景',
 '窗外的雨声，角落的木质桌椅，暖黄色灯光',
 '{"constraint":"雨天场景描写"}'::jsonb,
 '[]'::jsonb, 2, 0, 0, 0, 0,
 NOW(), NOW(), 1, 1),

(9003, 9999, 'relay-foreshadow-1', 'FORESHADOW', '神秘信件',
 '伏笔一：神秘信件',
 '一封被藏在抽屉里 20 年的信',
 '{"triggerChapter":15,"revealChapter":80}'::jsonb,
 '[]'::jsonb, 2, 0, 0, 0, 0,
 NOW(), NOW(), 1, 1);

-- 大纲（id 固定为 8001）
INSERT INTO novel_outline (
    id, project_id, title, summary, status, version, deleted,
    create_time, update_time, created_by, updated_by
) VALUES (
    8001, 9999, '第一卷大纲', '林萧的成长主线',
    0, 0, 0,
    NOW(), NOW(), 1, 1
);

-- 细纲（id 固定为 7001，关联大纲 8001）
INSERT INTO novel_chapter_outline (
    id, project_id, outline_id, chapter_no, title, summary,
    conflict, emotion_arc, key_scenes, characters_mentioned,
    word_count_target,
    status, version, deleted,
    create_time, update_time, created_by, updated_by
) VALUES (
    7001, 9999, 8001, 1, '第一章 雨夜',
    '林萧在咖啡馆第一次相遇',
    '内心冲突 vs 外部压力',
    '压抑 → 微妙变化',
    '["咖啡馆窗边 + 对面坐了陌生人"]'::jsonb,
    '[1]',
    3000,
    0, 0, 0,
    NOW(), NOW(), 1, 1
);

-- 章节（id 固定为 6001，关联大纲 8001 + 细纲 7001）
INSERT INTO novel_chapter (
    id, project_id, chapter_outline_id, chapter_no, title,
    status, version, deleted,
    create_time, update_time, created_by, updated_by
) VALUES (
    6001, 9999, 7001, 1, '第一章 雨夜',
    0, 0, 0,
    NOW(), NOW(), 1, 1
);

-- 角色（用于写作禁令合并验证，id=5001）
INSERT INTO novel_character (
    id, project_id, name, character_type, status, version, deleted,
    create_time, update_time, created_by, updated_by
) VALUES (
    5001, 9999, '林萧', 1,
    0, 0, 0,
    NOW(), NOW(), 1, 1
);