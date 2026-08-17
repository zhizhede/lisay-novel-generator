package com.zzdzz.common.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 登录校验注解：标记需要登录才能访问的接口。
 *
 * <p>匿名用户（AuthInterceptor 放行的无 token 请求）访问带此注解的接口时，
 * 由 {@code RequireLoginAspect} 兜底拦截并返回 {@code 1001 UNAUTHORIZED}。
 *
 * <p>与 {@link RequiresPermission} 共存：登录用户仍需权限码校验，两者互不侵入，
 * 保留 RBAC 语义。
 *
 * <pre>
 *   {@code
 *   @RequireLogin
 *   public Result<Void> create() { ... }
 *   }
 * </pre>
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface RequireLogin {
}
