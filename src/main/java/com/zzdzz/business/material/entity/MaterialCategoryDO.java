package com.zzdzz.business.material.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.zzdzz.common.persistence.entity.BaseAuditEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 素材分类 DO。
 *
 * <p>对应表 {@code material_category}（见 init-200-material-tables.sql §①）。
 *
 * <p>设计要点：
 * <ul>
 *   <li>{@code parent_id} 形成分类树（NULL=根分类）</li>
 *   <li>{@code code} 全局唯一（partial unique index 跨 scope）</li>
 *   <li>{@code scope_type} 0=GLOBAL 1=PRIVATE（私有分类按 userId 隔离）</li>
 * </ul>
 */
@Getter
@Setter
@TableName("material_category")
public class MaterialCategoryDO extends BaseAuditEntity {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 业务 code（CHARACTER/SCENE/PLOT/FORESHADOW/...） */
    private String code;

    /** 分类名 */
    private String name;

    /** 父分类 id（NULL=根） */
    private Long parentId;

    /** 同级排序 */
    private Short sortOrder;

    /** 图标 URL */
    private String icon;

    /** 描述 */
    private String description;

    /** 0=GLOBAL 1=PRIVATE */
    private Short scopeType;

    /** 私有分类所有者 userId */
    private Long ownerUserId;

    @Override
    public Long getId() {
        return id;
    }
}
