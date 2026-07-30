package com.zzdzz.common.exception.errorcode;

import com.zzdzz.common.result.ResultCode;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Component;

/**
 * 乐观锁异常 → 业务错误码 3001 OPTIMISTIC_LOCK 映射。
 *
 * <p>修复 🐛 #2：当两个并发请求同时 update 同一行时，MP 自动检测 version 不匹配
 * 抛 {@link OptimisticLockingFailureException}。之前走 {@code @ExceptionHandler(Exception.class)}
 * 兜底为 3000 INTERNAL_ERROR，前端无法识别"重试一下就好"的语义。
 *
 * <p>现在通过本 translator 优先识别，返回 3001 让前端可以走"重新加载后重试"流程。
 */
@Component
public class OptimisticLockTranslator implements ErrorCodeTranslator {

    @Override
    public int getOrder() {
        return 100;
    }

    @Override
    public Integer mapToBizErrorCode(Throwable t) {
        // 直接类型 + 走 cause chain（防止被包装）
        Throwable cur = t;
        while (cur != null) {
            if (cur instanceof OptimisticLockingFailureException) {
                return ResultCode.OPTIMISTIC_LOCK.getCode();
            }
            cur = cur.getCause();
        }
        return null;
    }
}
