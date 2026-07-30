package com.zzdzz.common.exception.errorcode;

import com.zzdzz.common.result.ResultCode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;

import java.sql.SQLException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * DB 唯一约束冲突 → 业务错误码映射。
 *
 * <p>PG SQLState 23505 = unique_violation。Translator 解析异常根因中的 constraint name，
 * 再按约定路由到具体业务错误码：
 * <pre>
 *   约束名包含 provider         → AI_PROVIDER_DUPLICATE_CODE   (4123)
 *   约束名包含 model            → AI_MODEL_DUPLICATE_CODE      (4125)
 *   约束名包含 user/username    → CLIENT_USER_ALREADY_EXISTS   (1009)
 *   约束名包含 role             → NOVEL_INVALID_STATUS_TRANSITION (6201)
 *   约束名包含 project/code     → DATA_DUPLICATE_GENERIC       (3006)
 *   其他唯一约束                → DATA_DUPLICATE_GENERIC       (3006)
 * </pre>
 *
 * <p>未匹配的 SQLState 不识别，返回 null 让下一个 translator 处理。
 */
@Slf4j
@Component
public class DataIntegrityTranslator implements ErrorCodeTranslator {

    private static final Pattern PG_CONSTRAINT_PATTERN = Pattern.compile("\"?([a-zA-Z_][a-zA-Z0-9_]*)\"?");

    @Override
    public int getOrder() {
        return 200;
    }

    @Override
    public Integer mapToBizErrorCode(Throwable t) {
        Throwable cur = t;
        while (cur != null) {
            if (cur instanceof DataIntegrityViolationException dive) {
                return mapDataIntegrity(dive);
            }
            cur = cur.getCause();
        }
        return null;
    }

    private Integer mapDataIntegrity(DataIntegrityViolationException dive) {
        String sqlState = extractSqlState(dive);
        if (!"23505".equals(sqlState)) {
            // 23503=fk_violation, 23514=check_violation 等 — 暂不处理
            return null;
        }
        String constraint = extractConstraintName(dive);
        if (constraint == null) {
            return ResultCode.DATA_ALREADY_EXISTS.getCode(); // 2002
        }
        String lower = constraint.toLowerCase();
        if (lower.contains("provider")) {
            return ResultCode.AI_PROVIDER_DUPLICATE_CODE.getCode();
        }
        if (lower.contains("model")) {
            return ResultCode.AI_MODEL_DUPLICATE_CODE.getCode();
        }
        if (lower.contains("user") || lower.contains("username")) {
            return ResultCode.CLIENT_USER_ALREADY_EXISTS.getCode();
        }
        if (lower.contains("role")) {
            return ResultCode.NOVEL_INVALID_STATUS_TRANSITION.getCode();
        }
        // 兜底：项目 code / 其他未识别约束
        return ResultCode.DATA_DUPLICATE_GENERIC.getCode();
    }

    private String extractSqlState(Throwable t) {
        Throwable cur = t;
        while (cur != null) {
            if (cur instanceof SQLException sqle && sqle.getSQLState() != null) {
                return sqle.getSQLState();
            }
            cur = cur.getCause();
        }
        return null;
    }

    private String extractConstraintName(Throwable t) {
        String msg = t.getMessage();
        if (msg == null) return null;
        // PG 错误信息形如:
        //   ERROR: duplicate key value violates unique constraint "uk_ai_provider_scope_owner_code"
        int idx = msg.indexOf("constraint");
        if (idx < 0) {
            return null;
        }
        String tail = msg.substring(idx);
        Matcher m = PG_CONSTRAINT_PATTERN.matcher(tail);
        // 跳过 "constraint" 本身，取第一个引号内的名字
        if (m.find()) {
            m.find(); // 第二次 find 才是真正的 constraint name
            return m.group(1);
        }
        return null;
    }
}
