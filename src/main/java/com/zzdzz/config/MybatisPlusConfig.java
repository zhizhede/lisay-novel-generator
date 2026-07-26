package com.zzdzz.config;

import com.baomidou.mybatisplus.annotation.DbType;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.OptimisticLockerInnerInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.PaginationInnerInterceptor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * MyBatis-Plus 配置：分页插件 + 乐观锁插件
 * <p>
 * 数据隔离由 {@link com.zzdzz.common.annotation.DataScope} 注解 +
 * {@link com.zzdzz.auth.aspect.DataScopeAspect} AOP 实现，无需 SQL 拦截器。
 * <p>
 * {@link com.zzdzz.common.persistence.entity.BaseAuditEntity} 全表 {@code @Version} 乐观锁字段,
 * 必须注册 {@link OptimisticLockerInnerInterceptor},否则 SQL 模板会生成 {@code WHERE version=?}
 * 但拦截器不绑定 {@code MP_OPTLOCK_VERSION_ORIGINAL},登录/更新会抛
 * {@code Parameter 'MP_OPTLOCK_VERSION_ORIGINAL' not found}。
 */
@Configuration
public class MybatisPlusConfig {

    @Bean
    public MybatisPlusInterceptor mybatisPlusInterceptor() {
        MybatisPlusInterceptor interceptor = new MybatisPlusInterceptor();
        // 乐观锁插件 - 必须放在最前(Multi-Tenant/DataScope 类用了不同的拦截器级别)
        // 解决 BaseAuditEntity.@Version 子类继承字段的 SQL 绑定
        interceptor.addInnerInterceptor(new OptimisticLockerInnerInterceptor());
        // PG 分页插件
        interceptor.addInnerInterceptor(new PaginationInnerInterceptor(DbType.POSTGRE_SQL));
        return interceptor;
    }
}