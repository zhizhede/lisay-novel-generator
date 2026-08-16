-- ============================================================
--  migrate-62-schema-fix-missing-columns.sql
--  修复 DB schema 漂移（启动 fail-fast / 定时任务 fail：column does not exist）
--
--  背景：
--    init-100 已正确声明 novel_outline / novel_chapter_outline / novel_chapter
--    的 error_message 列（TEXT），但**用户的 DB 实际跑过的 init/init-201（material
--    fix 版）/migrate-25（shared sys 表）三处漏了部分列**，导致 DO 字段映射到
--    DB 不存在的列。涉及 5 张表：
--
--    1) sys_role_permission 缺 status 列
--       migrate-25 建表时漏掉，但 SysRolePermissionDO 声明了该字段
--       （对齐老表 sys_client_role_permission.status 语义：1=启用 0=禁用）。
--       ClientDataInitializer 兜底同步绑定 insert 时踩缺列 → 启动失败。
--
--    2) material 缺 error_message 列
--       init-201（fix 版重建）漏了 init-200 里已有的 error_message 列，
--       NovelMaterialDO 声明了该字段；GenerationTimeoutRecoveryService
--       的 update 带出该列 → 定时任务失败。
--
--    3) novel_chapter 缺 error_message 列
--       init-100 已声明该列，但**用户的 DB 可能是早期建的**没跑过 init-100
--       完整版。NovelChapterDO 声明该字段，recoverChapters 定时任务 UPDATE 缺列。
--
--    4) novel_chapter_outline 缺 error_message 列
--       同上，NovelChapterOutlineDO 声明该字段，recoverChapterOutlines 定时任务 UPDATE 缺列。
--
--    5) novel_outline 缺 error_message 列
--       同上，NovelOutlineDO 声明该字段，recoverOutlines 定时任务 UPDATE 缺列。
--
--  执行：psql -d novel_generator -f src/main/resources/db/migrate/migrate-62-schema-fix-missing-columns.sql
--  幂等：ADD COLUMN IF NOT EXISTS，可重复执行。
-- ============================================================

-- 1. sys_role_permission.status（对齐老中间表语义）
ALTER TABLE sys_role_permission ADD COLUMN IF NOT EXISTS status SMALLINT NOT NULL DEFAULT 1;
COMMENT ON COLUMN sys_role_permission.status IS '1=启用 0=禁用（对齐 sys_client_role_permission.status）';

-- 2. material.error_message（对齐生成状态机 status=5 的失败信息）
ALTER TABLE material ADD COLUMN IF NOT EXISTS error_message VARCHAR(1000);
COMMENT ON COLUMN material.error_message IS '生成失败错误信息（status=5 时填）';

-- 3. novel_chapter.error_message（章节正文生成失败信息）
ALTER TABLE novel_chapter ADD COLUMN IF NOT EXISTS error_message TEXT;
COMMENT ON COLUMN novel_chapter.error_message IS '生成失败错误信息（status=5 时填）';

-- 4. novel_chapter_outline.error_message（细纲生成失败信息）
ALTER TABLE novel_chapter_outline ADD COLUMN IF NOT EXISTS error_message TEXT;
COMMENT ON COLUMN novel_chapter_outline.error_message IS '生成失败错误信息（status=5 时填）';

-- 5. novel_outline.error_message（大纲生成失败信息）
ALTER TABLE novel_outline ADD COLUMN IF NOT EXISTS error_message TEXT;
COMMENT ON COLUMN novel_outline.error_message IS '生成失败错误信息（status=5 时填）';