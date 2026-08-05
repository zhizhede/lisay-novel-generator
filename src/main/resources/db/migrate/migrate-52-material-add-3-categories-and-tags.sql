-- ============================================================
--  migrate-52-material-add-3-categories-and-tags.sql
--  P4 素材库补 3 个顶层分类（D-2 11 类目规范）+ 标签扩展（D-2）
--
--  背景：
--    init-200 已 seed 8 个顶层分类：
--      CHARACTER / SCENE / PLOT / FORESHADOW / WORLDBUILDING /
--      DIALOGUE / QUOTE / SETTING
--    + 7 个 WORLDBUILDING 子分类
--    + 8 个标签（主角/反派/魔法/战斗/爱情/悬疑/背景/高潮）
--
--  P4 D-2 补 3 类目 + 扩展标签：
--    - ITEM        物品（信物/徽章/重要道具）
--    - MAGIC_SCROLL 法术/技能
--    - WEAPON      武器
--
--  + 标签扩展（D-2 §2）：
--    - protagonist-faction  主角团
--    - supporting           配角
--    - named-group          有名字群体
--    - extra                路人
--    - foreshadow-active    活跃伏笔
--    - worldview-core       世界观核心
--
--  Idempotent: ON CONFLICT DO NOTHING
-- ============================================================

INSERT INTO material_category (id, code, name, parent_id, sort_order, scope_type, create_time, update_time)
VALUES
    (2001009, 'ITEM',         '物品',     NULL, 90,  0, NOW(), NOW()),
    (2001010, 'MAGIC_SCROLL', '法术/技能', NULL, 100, 0, NOW(), NOW()),
    (2001011, 'WEAPON',       '武器',     NULL, 110, 0, NOW(), NOW())
ON CONFLICT (id) DO NOTHING;

INSERT INTO material_tag (id, code, name, color, scope_type, create_time, update_time)
VALUES
    (2002009, 'protagonist-faction',  '主角团',      '#FF6B6B', 0, NOW(), NOW()),
    (2002010, 'supporting',           '配角',        '#74B9FF', 0, NOW(), NOW()),
    (2002011, 'named-group',          '有名字群体',  '#A29BFE', 0, NOW(), NOW()),
    (2002012, 'extra',                '路人',        '#DFE6E9', 0, NOW(), NOW()),
    (2002013, 'foreshadow-active',    '活跃伏笔',    '#FD79A8', 0, NOW(), NOW()),
    (2002014, 'worldview-core',       '世界观核心',  '#6C5CE7', 0, NOW(), NOW())
ON CONFLICT (id) DO NOTHING;