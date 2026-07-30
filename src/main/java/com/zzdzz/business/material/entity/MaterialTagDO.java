package com.zzdzz.business.material.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.zzdzz.common.persistence.entity.BaseAuditEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 素材标签 DO。
 *
 * <p>对应表 {@code material_tag}（见 init-200-material-tables.sql §③）。
 *
 * <p>设计要点：
 * <ul>
 *   <li>{@code code} 业务唯一（按 scope + createdBy + code）</li>
 *   <li>{@code scopeType} 0=GLOBAL 系统标签 1=PROJECT 2=PRIVATE 用户标签</li>
 *   <li>{@code useCount} 标签热度（被引用次数）</li>
 * </ul>
 */
@Getter
@Setter
@TableName("material_tag")
public class MaterialTagDO extends BaseAuditEntity {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 业务 code（英文 slug） */
    private String code;

    /** 标签名 */
    private String name;

    /** 颜色（#FF0000） */
    private String color;

    /** 描述 */
    private String description;

    /** 标签被使用次数 */
    private Integer useCount;

    /** 0=GLOBAL 1=PROJECT 2=PRIVATE */
    private Short scopeType;

    @Override
    public Long getId() {
        return id;
    }
}
