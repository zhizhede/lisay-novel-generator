-- ============================================================
-- 测试数据清理（@Sql AFTER_TEST_METHOD）
-- ============================================================
-- 删除所有 ai_skill_definition 中以 test.* / e2e.* / hot.* / skill.* 开头的记录
-- （保留生产种子数据 novel.outline / novel.chapter / novel.polish）
--
-- 使用子查询包裹，因为 DELETE 不能直接引用被删除的表
-- ============================================================

DELETE FROM ai_skill_definition
WHERE code IN (
    SELECT code FROM ai_skill_definition
    WHERE code LIKE 'test.%'
       OR code LIKE 'e2e.%'
       OR code LIKE 'hot.%'
       OR code LIKE 'skill.%'
       OR code LIKE 'health.%'
       OR code LIKE 'reload.%'
       OR code LIKE 'auth.%'
       OR code LIKE 'cn.%'
       OR code LIKE 'utf8.%'
       OR code LIKE 'timeout.%'
       OR code LIKE 'full.%'
       OR code LIKE 'live.%'
       OR code LIKE 'gone.%'
       OR code LIKE 'disabled.%'
       OR code LIKE 'prompt.%'
       OR code LIKE 'ghost.%'
       OR code LIKE 'mdc.%'
);