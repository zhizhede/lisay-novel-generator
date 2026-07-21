package com.zzdzz.common.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 权限校验注解：用于 Controller 方法上
 * <pre>
 *   {@code
 *   @RequiresPermission("novel:create")
 *   public Result<Void> create() { ... }
 *   }
 * </pre>
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface RequiresPermission {

    /** 权限编码，如 novel:create */
    String value();

    /** 多个权限满足其一即可（OR） */
    String[] any() default {};

    /** 必须拥有全部权限（AND） */
    String[] all() default {};
}