package com.zzdzz.auth.aspect;

import com.zzdzz.common.annotation.DataScope;
import com.zzdzz.common.context.UserContext;
import com.zzdzz.common.datascope.DataScopeContext;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.stereotype.Component;

/**
 * 数据隔离 AOP：自动按 userType 判断。
 * <ul>
 *   <li>ADMIN → skip（看全局数据）</li>
 *   <li>CLIENT → 不跳过（按 user_id 过滤）</li>
 *   <li>显式 skip=true → 强制 skip</li>
 * </ul>
 */
@Slf4j
@Aspect
@Component
public class DataScopeAspect {

    @Around("@annotation(dataScope)")
    public Object around(ProceedingJoinPoint pjp, DataScope dataScope) throws Throwable {
        // 显式 skip=true，或者当前是 admin，都直接 skip
        boolean shouldSkip = dataScope.skip() || UserContext.isAdmin();
        try {
            if (shouldSkip) {
                DataScopeContext.skip();
                log.debug("DataScope skip (admin={}, explicit={}): {}",
                        UserContext.isAdmin(), dataScope.skip(), pjp.getSignature().toShortString());
            }
            return pjp.proceed();
        } finally {
            DataScopeContext.clear();
        }
    }
}
