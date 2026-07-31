-- ============================================================
--  clean-reset-all-tables.sql
--  P3 Day 3.5 - 每次跑测试前的清场脚本（grilling 决策 4-A）
--
--  策略：清空业务运行时数据 + AI 运行时数据 + 登录 token
--  保留：
--    - sys_*           系统账号（admin/123456, auditor 等持续可登录）
--    - ai_skill_definition    DB 化 skill seed（测试不会改）
--    - ai_provider_config    DB 化 provider seed（测试不会改）
--    - ai_model_config       DB 化 model seed（测试不会改）
--    - ai_tool_definition    Tool 配置 seed
--
--  用法：
--    cat scripts/clean-reset-all-tables.sql | docker exec -i pg-vector psql -U postgres -d novel_generator
--    或在 verify-p3-all.ps1 调度脚本中调用
--
--  执行时间：< 1s（TRUNCATE 不写 WAL）
--  风险：低（仅清数据，不动 schema 与 seed）
-- ============================================================

BEGIN;

-- 1. sys_refresh_token - 旧登录 token（避免上次的 token 残留干扰）
TRUNCATE TABLE sys_refresh_token;

-- 2. workflow_* (4 张) - 业务运行时
TRUNCATE TABLE
    workflow_node_chat_message,
    workflow_node_instance,
    workflow_instance,
    workflow_definition
RESTART IDENTITY CASCADE;

-- 3. novel_* (19 张) - 业务数据
TRUNCATE TABLE
    novel_event_log,
    novel_chapter_version,
    novel_chapter,
    novel_chapter_outline,
    novel_outline_node,
    novel_outline,
    novel_volume,
    novel_character_appearance,
    novel_character_relationship,
    novel_character,
    novel_world_artifacts,
    novel_world_location,
    novel_world_organizations,
    novel_world_power_system,
    novel_world_races,
    novel_world_rules,
    novel_world_time,
    novel_worldbuilding,
    novel_project
RESTART IDENTITY CASCADE;

-- 4. ai 运行时数据（对话 / 审计 / 记忆 / 知识切片）
TRUNCATE TABLE
    ai_chat_message,
    ai_chat_session,
    ai_audit_log,
    ai_config_audit_log,
    ai_memory,
    ai_knowledge_chunk
RESTART IDENTITY CASCADE;

-- 5. material_* (4 张) - 素材库
TRUNCATE TABLE
    material_tag_relation,
    material_tag,
    material_category,
    material
RESTART IDENTITY CASCADE;

COMMIT;

-- ============================================================
-- 验证：业务表应为 0 行，配置 seed 表保留
-- ============================================================
SELECT
    'business_tables_cleared' AS check_group,
    COUNT(*) FILTER (WHERE table_name LIKE 'novel_%' OR table_name LIKE 'workflow_%' OR table_name LIKE 'ai_chat_%' OR table_name LIKE 'ai_audit_%' OR table_name LIKE 'ai_config_%' OR table_name LIKE 'ai_memory' OR table_name LIKE 'ai_knowledge_%' OR table_name LIKE 'material_%') AS truncated_business_tables,
    COUNT(*) FILTER (WHERE table_name LIKE 'sys_%' OR table_name IN ('ai_skill_definition','ai_provider_config','ai_model_config','ai_tool_definition')) AS preserved_config_tables
FROM information_schema.tables
WHERE table_schema = 'public' AND table_type = 'BASE TABLE';

DO $$ BEGIN RAISE NOTICE 'clean-reset OK'; END $$;