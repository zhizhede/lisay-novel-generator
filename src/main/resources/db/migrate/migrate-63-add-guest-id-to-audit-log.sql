-- ============================================================
--  migrate-63-add-guest-id-to-audit-log.sql
--  ai_audit_log 增加 guest_id 列（匿名 AI 调用的设备级身份）
--
--  背景：client 端匿名开放 AI 对话 / Skill 调用后，匿名请求没有
--    user_id，需要 guest_id（前端 localStorage 持久化的 UUID）标记
--    设备身份，用于计费审计与后续风控分析。
--
--  执行：psql -d novel_generator -f src/main/resources/db/migrate/migrate-63-add-guest-id-to-audit-log.sql
--  幂等：ADD COLUMN IF NOT EXISTS / CREATE INDEX IF NOT EXISTS，可重复执行。
-- ============================================================

ALTER TABLE ai_audit_log ADD COLUMN IF NOT EXISTS guest_id VARCHAR(64);
COMMENT ON COLUMN ai_audit_log.guest_id IS '匿名设备身份（前端 localStorage 持久化 UUID，user_id 为空时填写）';

CREATE INDEX IF NOT EXISTS idx_ai_audit_guest_id ON ai_audit_log(guest_id);
