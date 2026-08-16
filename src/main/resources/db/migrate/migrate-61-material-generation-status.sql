-- ============================================================
--  migrate-61-material-generation-status.sql
--  统一 material.status 为生成流语义，并补 error_message 列
--
--  背景：material 表最初定义为"审核流"（0=草稿 1=已审核 2=已归档），
--        但生成流程（StreamedGenerationService.generateMaterialStreamed）
--        实际把它当"生成流"用（1=生成中 2=已生成 5=失败）。语义冲突导致
--        GenerationTimeoutRecoveryService 无法安全扫描素材卡死记录。
--        本迁移统一为生成流（0-5），并补 error_message 列，与章节/细纲/大纲
--        等其他生成实体对齐。
-- ============================================================

-- 1. material 表补 error_message 列（若不存在）
ALTER TABLE material ADD COLUMN IF NOT EXISTS error_message VARCHAR(1000);

-- 2. 更新 status / error_message 列注释为生成流语义
COMMENT ON COLUMN material.status IS '生成状态机：0=草稿 1=生成中 2=已生成 3=已校对 4=已发布 5=生成失败';
COMMENT ON COLUMN material.error_message IS '生成失败错误信息（status=5 时填）';
