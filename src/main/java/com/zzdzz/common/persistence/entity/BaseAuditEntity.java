package com.zzdzz.common.persistence.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableLogic;
import lombok.Getter;

import java.io.Serializable;
import java.time.OffsetDateTime;

/**
 * 所有业务 DO（Data Object）的公共字段基类。
 *
 * <p>承载 5 个字段：{@code create_time} / {@code update_time} / {@code deleted} /
 * {@code created_by} / {@code updated_by}。{@code status} 字段不进基类——
 * 跨业务表语义不一致（启用/禁用、激活/草稿、成功/失败），
 * 由子类按业务需求自行声明。详见 DEVELOPMENT-STANDARDS §3.5。
 *
 * <p>字段是 {@code public final} 且无 setter 的原因：
 * <ul>
 *   <li>字段语义不可变——只能由 MyBatis-Plus / MetaObjectHandler / DB 触发器写入</li>
 *   <li>无 setter 防止业务代码绕过填充策略直接修改审计时间 / 创建人</li>
 *   <li>子类不允许重写这 5 个字段</li>
 * </ul>
 *
 * <p>P1 历史表（{@code created_at} / {@code updated_at} 命名）需先跑
 * {@code migrate-1-统一软删除规范.sql} 重命名后再继承本类。
 *
 * @see com.zzdzz.common.persistence.handler.AuditMetaObjectHandler
 */
@Getter
public abstract class BaseAuditEntity implements Serializable {

    /** 创建时间（应用层 MetaObjectHandler 填，DB 触发器兜底） */
    @TableField(value = "create_time", fill = FieldFill.INSERT)
    public final OffsetDateTime createTime;

    /** 更新时间（应用层 + DB 触发器双保险） */
    @TableField(value = "update_time", fill = FieldFill.INSERT_UPDATE)
    public final OffsetDateTime updateTime;

    /** 软删除标记（0=未删 1=已删，MyBatis-Plus {@code @TableLogic} 自动处理） */
    @TableLogic
    @TableField(value = "deleted")
    public final Short deleted;

    /**
     * 创建人（userId，由 MetaObjectHandler 从 {@code UserContext} 提取；
     * 无登录态返回 {@code null}）。{@code Long} 类型与 {@code sys_*} 表 {@code BIGINT}
     * 对齐；{@code ai_*} 表当前为 {@code VARCHAR(64)}，需通过 init-2 §P2-3/§P2-4/§P2-5
     * DDL 迁移为 {@code BIGINT} 后才能保持类型一致。
     */
    @TableField(value = "created_by", fill = FieldFill.INSERT)
    public final Long createdBy;

    /** 更新人（userId） */
    @TableField(value = "updated_by", fill = FieldFill.INSERT_UPDATE)
    public final Long updatedBy;

    /** 无参构造（MyBatis-Plus 反射实例化必用）+ {@code protected} 防外部直接 {@code new} */
    protected BaseAuditEntity() {
        this.createTime = null;
        this.updateTime = null;
        this.deleted = 0;        // 默认未删除
        this.createdBy = null;
        this.updatedBy = null;
    }
}