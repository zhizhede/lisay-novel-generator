package com.zzdzz.common.persistence.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.Version;
import lombok.Getter;

import java.io.Serializable;
import java.time.OffsetDateTime;

/**
 * 所有业务 DO（Data Object）的公共字段基类。
 *
 * <p>承载 6 个字段：{@code create_time} / {@code update_time} / {@code deleted} /
 * {@code created_by} / {@code updated_by} / {@code version}。
 * {@code status} 字段不进基类——
 * 跨业务表语义不一致（启用/禁用、激活/草稿、成功/失败），
 * 由子类按业务需求自行声明。详见 DEVELOPMENT-STANDARDS §3.5。
 *
 * <p>字段是 {@code public final} 且无 setter 的原因：
 * <ul>
 *   <li>字段语义不可改——只能由 MyBatis-Plus / MetaObjectHandler / DB 触发器写入</li>
 *   <li>无 setter 防止业务代码绕过填充策略直接修改审计时间 / 创建人</li>
 *   <li>子类不允许重写这 6 个字段</li>
 * </ul>
 *
 * <p>P3 扩展（2026-07-26，新增 {@code version} 字段，详见 §3.5.5）：
 * <ul>
 *   <li>{@code version} 字段加 {@link Version}，由 MyBatis-Plus 自动乐观锁（{@code SET version = version + 1 WHERE version = ?}）</li>
 *   <li>所有继承本类的 DO 自动获得乐观锁能力，无需在子类重复声明</li>
 *   <li>已有 {@code ai_skill_definition.version} / {@code ai_tool_definition.version} 是<b>业务版本号</b>（缓存失效）
 *       与本字段语义不同，已重命名为 {@code cacheVersion}，避免冲突</li>
 * </ul>
 *
 * <p>P3 扩展（2026-07-26，新增抽象方法 {@link #getId()}）：
 * <ul>
 *   <li>{@link #getId()} 由子类实现（返回 {@code @TableId} 主键），供基类方法统一访问</li>
 *   <li>主要用于 {@code AbstractGenerationService} 等通用基类，避免泛型擦除后无法访问主键</li>
 * </ul>
 *
 * <p>P1 历史账（{@code created_at} / {@code updated_at} 命名）需先跑
 * {@code migrate-1-统一软删除规范.sql} 重命名后再继承本类。
 *
 * @see com.zzdzz.common.persistence.handler.AuditMetaObjectHandler
 */
@Getter
public abstract class BaseAuditEntity implements Serializable {

    /**
     * 主键 ID（由子类实现，返回 {@code @TableId} 字段值）。
     *
     * <p>P3 抽象方法（2026-07-26）：所有 DO 都必须有主键，本方法由子类实现返回主键值。
     * 这样基类通用代码（如 {@code AbstractGenerationService}）可以直接通过泛型访问主键，
     * 避免反射或类型转换。
     *
     * <p>典型实现（子类）：
     * <pre>{@code
     * @TableId(type = IdType.ASSIGN_ID)
     * private Long id;
     *
     * @Override
     * public Long getId() {
     *     return id;
     * }
     * }</pre>
     *
     * @return 主键 ID（{@code @TableId} 字段值）
     */
    public abstract Long getId();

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
     * 创建人（userId，由 MetaObjectHandler 从 {@code UserContext} 提取，
     * 无登录态返回 {@code null}）。{@code Long} 类型与 {@code sys_*} 表 {@code BIGINT}
     * 对齐；{@code ai_*} 表当前为 {@code VARCHAR(64)}，需通过 init-2 §P2-3/§P2-4/§P2-5
     * DDL 迁移为 {@code BIGINT} 后才能保持类型一致。
     */
    @TableField(value = "created_by", fill = FieldFill.INSERT)
    public final Long createdBy;

    /** 更新人（userId） */
    @TableField(value = "updated_by", fill = FieldFill.INSERT_UPDATE)
    public final Long updatedBy;

    /**
     * 乐观锁版本号（P3-now 2026-07-26 新增）。
     *
     * <p>MyBatis-Plus {@code @Version} 注解：
     * <ul>
     *   <li>insert 时自动写入 {@code 0}</li>
     *   <li>update 时自动追加 {@code WHERE version = ?} + {@code SET version = version + 1}</li>
     *   <li>影响行数为 0 抛 {@code OptimisticLockerException}（业务层捕获后自行处理）</li>
     * </ul>
     *
     * <p>与 {@code ai_skill_definition.cacheVersion} / {@code ai_tool_definition.cacheVersion}
     * （业务版本号，用于缓存失效）不同，本字段由 MP 自动维护，业务代码无需手动 +1。
     */
    @Version
    @TableField(value = "version", fill = FieldFill.INSERT)
    public final Integer version;

    /**
     * 显式 getter：{@code version} 是 {@code public} 字段，Lombok {@code @Getter} 不会为
     * {@code public} 字段生成 getter（更准确地说：当字段已有可见访问入口时,Lombok 跳过 getter 生成,
     * 避免与直接字段访问语义冲突）。OptLocker 通过 {@link com.baomidou.mybatisplus.extension.plugins.inner.OptimisticLockerInnerInterceptor}
     * 反写版本号时依赖 JavaBean 风格 getter,故显式声明。真正的参数绑定由
     * {@link com.zzdzz.config.MybatisPlusConfig} 注册的 OptLocker 拦截器完成。
     */
    public Integer getVersion() {
        return this.version;
    }

    /** 无参构造（MyBatis-Plus 反射实例化必需）+ {@code protected} 防止外部直接 {@code new} */
    protected BaseAuditEntity() {
        this.createTime = null;
        this.updateTime = null;
        this.deleted = 0;        // 默认未删除
        this.createdBy = null;
        this.updatedBy = null;
        this.version = 0;        // 乐观锁初始版本
    }
}