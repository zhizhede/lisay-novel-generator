-- ============================================================
-- migrate-4-parse-varchar-length.sql
-- 修复 novel_parse_job.error_code / stage / current_stage 字段长度不够
--
-- 背景（2026-08-08 真教训）：
-- AbstractParseStageService.execute() self-invocation bug 修好后，
-- 阶段失败 → updateFailure() 写入 errorCode = "NOVEL_PARSE_CHARACTER_EXTRACT_FAILED"
-- → 38 字符，超 VARCHAR(32)。
-- 嵌套触发 updateFailure() 又写更长异常堆栈，最终 updateById 失败，
-- 整条流水线卡 FAILED 但状态机无法推进。
--
-- 修复方案：
-- 把 VARCHAR(32) 扩到 VARCHAR(64)，确保阶段错误码最大长度（≤40 字符）有 1.5x 余量。
--
-- 同类问题字段：
--   stage              VARCHAR(32) → VARCHAR(64)   PENDING/COMPLETED/FAILED/... (≤17 字符) 但留余量
--   current_stage      VARCHAR(32) → VARCHAR(64)   同上
--   error_code         VARCHAR(32) → VARCHAR(64)   NOVEL_PARSE_CHARACTER_EXTRACT_FAILED (38 字符)
--
-- 执行：psql -d novel_generator -f src/main/resources/db/migrate/migrate-4-parse-varchar-length.sql
-- ============================================================

ALTER TABLE novel_parse_job
    ALTER COLUMN stage          TYPE VARCHAR(64),
    ALTER COLUMN current_stage  TYPE VARCHAR(64),
    ALTER COLUMN error_code     TYPE VARCHAR(64);

-- 验证
COMMENT ON COLUMN novel_parse_job.stage         IS '业务阶段：PENDING/CHAPTER_SPLIT/CHAPTER_OUTLINE/CHARACTER_EXTRACT/BOOK_OUTLINE/COMPLETED/FAILED（已扩 32→64）';
COMMENT ON COLUMN novel_parse_job.current_stage IS '当前阶段（断线重放）（已扩 32→64）';
COMMENT ON COLUMN novel_parse_job.error_code    IS '业务错误码（如 NOVEL_PARSE_CHARACTER_EXTRACT_FAILED，已扩 32→64）';
