package com.zzdzz.common.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 数据隔离注解
 *
 * <p>标识当前方法的「数据隔离策略」：
 * <ul>
 *   <li>默认（不带或 skip=false）：当前用户仅能访问自己的数据（WHERE user_id = 当前用户）</li>
 *   <li>skip=true：跳过用户隔离（管理员查询、跨用户操作）</li>
 * </ul>
 *
 * <p>用法示例：
 * <pre>
 *   {@code
 *   // 普通用户查询自己的小说（受隔离保护）
 *   @DataScope
 *   public List<Novel> myNovels() {
 *       return novelMapper.selectList(
 *           new LambdaQueryWrapper<Novel>().eq(Novel::getUserId, UserContext.getUserId())
 *       );
 *   }
 *
 *   // 管理员查询所有小说（跳过隔离）
 *   @DataScope(skip = true)
 *   @RequiresPermission("admin:novel:list")
 *   public List<Novel> allNovels() {
 *       return novelMapper.selectList(null);
 *   }
 *   }
 * </pre>
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface DataScope {

    /** 是否跳过用户级隔离 */
    boolean skip() default false;
}