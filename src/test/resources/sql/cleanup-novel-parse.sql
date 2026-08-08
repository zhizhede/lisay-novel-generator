-- ============================================================================
-- cleanup-novel-parse.sql
-- P4 - M2.9 集成测试 cleanup（Spring 友好的 SQL）
--
-- 不使用 PL/pgSQL（Spring SQL ScriptUtils 不支持 $$ ... $$），
-- 改为单条 DELETE 语句，容忍表不存在（Spring 容忍单条失败）。
--
-- 重要前提：测试环境必须先手动执行 init-350-novel-parse-tables.sql：
--   psql -d novel_generator -f src/main/resources/db/init/init-350-novel-parse-tables.sql
-- ============================================================================

DELETE FROM novel_parse_log;
DELETE FROM novel_parse_chapter_rag;
DELETE FROM novel_parse_character;
DELETE FROM novel_parse_chapter;
DELETE FROM novel_parse_job;