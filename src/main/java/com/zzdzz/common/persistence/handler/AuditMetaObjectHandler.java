package com.zzdzz.common.persistence.handler;

import com.baomidou.mybatisplus.core.handlers.MetaObjectHandler;
import com.zzdzz.common.context.UserContext;
import org.apache.ibatis.reflection.MetaObject;
import org.springframework.stereotype.Component;

import java.time.OffsetDateTime;

/**
 * MyBatis-Plus 全局审计字段填充 Handler。
 *
 * <p>配套 {@link com.zzdzz.common.persistence.entity.BaseAuditEntity} 基类的
 * {@code FieldFill.INSERT} / {@code FieldFill.INSERT_UPDATE} 自动填充策略。
 *
 * <p>5 个字段填充规则：
 * <ul>
 *   <li>{@code createTime} / {@code updateTime}（insert 时）：{@code OffsetDateTime.now()}</li>
 *   <li>{@code createdBy} / {@code updatedBy}（insert 时）：{@link UserContext#getUserId()}，无登录态返回 {@code null}</li>
 *   <li>{@code updateTime} / {@code updatedBy}（update 时）：每次更新覆盖</li>
 * </ul>
 *
 * <p>{@code createdBy/updatedBy} 选 {@code Long userId} 而非 {@code String username} 的原因：
 * auth 域（{@code sys_admin_*}）DDL 已用 {@code BIGINT} 存用户ID，保留审计追溯能力。
 * ai 域（{@code ai_provider_config} 等）当前用 {@code VARCHAR(64)} 存 username，
 * 需通过 init-2 §P2-3/§P2-4/§P2-5 DDL 迁移为 {@code BIGINT}。
 *
 * @see com.zzdzz.common.persistence.entity.BaseAuditEntity
 * @see UserContext#getUserId()
 */
@Component
public class AuditMetaObjectHandler implements MetaObjectHandler {

    @Override
    public void insertFill(MetaObject metaObject) {
        OffsetDateTime now = OffsetDateTime.now();
        Long userId = currentUserId();
        strictInsertFill(metaObject, "createTime", OffsetDateTime.class, now);
        strictInsertFill(metaObject, "updateTime", OffsetDateTime.class, now);
        strictInsertFill(metaObject, "createdBy",  Long.class,          userId);
        strictInsertFill(metaObject, "updatedBy",  Long.class,          userId);
    }

    @Override
    public void updateFill(MetaObject metaObject) {
        strictUpdateFill(metaObject, "updateTime", OffsetDateTime.class, OffsetDateTime.now());
        strictUpdateFill(metaObject, "updatedBy", Long.class, currentUserId());
    }

    /**
     * 提取当前登录用户 ID。无登录态（无 SecurityContext / ThreadLocal 未绑定）时返回 {@code null}，
     * 由 DDL 兜底（{@code NULL} 允许）。
     *
     * <p>从 {@link UserContext} 取 userId——这是项目自研的轻量上下文封装
     * （非 Spring Security），由拦截器在请求开始时 set，结束时 clear。
     */
    private Long currentUserId() {
        try {
            return UserContext.getUserId();
        } catch (Exception e) {
            return null;
        }
    }
}