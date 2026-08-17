package com.zzdzz.auth.shared.aspect;

import com.zzdzz.common.annotation.RequireLogin;
import com.zzdzz.common.context.UserContext;
import com.zzdzz.common.exception.BizException;
import com.zzdzz.common.result.ResultCode;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * 登录校验切面：{@link RequireLogin} 标记的接口要求已登录。
 *
 * <p>匿名请求由 {@code AuthInterceptor} 放行到 Controller 层后，由本切面兜底拦截：
 * {@link UserContext#getUserId()} 为 null 即未登录，抛 {@code 1001 UNAUTHORIZED}。
 *
 * <p>与 {@link SysPermissionAspect} 共存：本切面只校验"是否登录"，权限码校验仍由
 * {@code SysPermissionAspect} 负责。{@code @Order(0)} 保证先于权限切面执行——
 * 未登录时 UserContext.getRoles() 为空，若先走权限切面会误报 FORBIDDEN 而非 1001。
 */
@Slf4j
@Aspect
@Component
@Order(0)
public class RequireLoginAspect {

    @Around("@annotation(requireLogin)")
    public Object check(ProceedingJoinPoint pjp, RequireLogin requireLogin) throws Throwable {
        if (UserContext.getUserId() == null) {
            throw new BizException(ResultCode.UNAUTHORIZED);
        }
        return pjp.proceed();
    }
}
