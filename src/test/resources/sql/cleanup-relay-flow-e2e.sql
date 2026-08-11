-- ============================================================
-- 接力式生成链路 E2E 测试清理（@Sql AFTER_TEST_METHOD）
-- ============================================================
-- 注意：DELETE 必须按外键依赖顺序（先删子表再删父表）

DELETE FROM material_relation WHERE material_id IN (9001, 9002, 9003);
DELETE FROM material WHERE id IN (9001, 9002, 9003);
DELETE FROM novel_chapter WHERE id = 6001;
DELETE FROM novel_chapter_outline WHERE id = 7001;
DELETE FROM novel_outline WHERE id = 8001;
DELETE FROM novel_character WHERE id = 5001;
DELETE FROM novel_project WHERE id = 9999;