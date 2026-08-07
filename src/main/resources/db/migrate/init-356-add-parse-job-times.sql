-- ============================================================
--  init-356-add-parse-job-times.sql
--  P4 - M2.9 集成测试发现：novel_parse_job 缺 start_time / end_time 字段
--
--  修复：补建缺失字段
-- ============================================================

ALTER TABLE novel_parse_job
    ADD COLUMN IF NOT EXISTS start_time TIMESTAMP,
    ADD COLUMN IF NOT EXISTS end_time   TIMESTAMP;

COMMENT ON COLUMN novel_parse_job.start_time IS '任务开始时间（手动设置，不依赖 BaseAuditEntity.createTime）';
COMMENT ON COLUMN novel_parse_job.end_time   IS '任务结束时间（COMPLETED / FAILED / CANCELED 时设置）';