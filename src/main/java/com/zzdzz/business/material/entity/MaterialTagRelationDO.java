package com.zzdzz.business.material.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.zzdzz.common.persistence.entity.BaseAuditEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 素材-标签多对多关联 DO。
 *
 * <p>对应表 {@code material_tag_relation}（见 init-200-material-tables.sql §④）。
 *
 * <p>设计要点：
 * <ul>
 *   <li>同一素材下同一标签只一条（partial unique index）</li>
 *   <li>{@code sortOrder} 同一素材下标签排序（用户可自定义标签展示顺序）</li>
 * </ul>
 */
@Getter
@Setter
@TableName("material_tag_relation")
public class MaterialTagRelationDO extends BaseAuditEntity {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 素材 id */
    private Long materialId;

    /** 标签 id */
    private Long tagId;

    /** 同一素材下标签排序 */
    private Short sortOrder;

    @Override
    public Long getId() {
        return id;
    }
}
