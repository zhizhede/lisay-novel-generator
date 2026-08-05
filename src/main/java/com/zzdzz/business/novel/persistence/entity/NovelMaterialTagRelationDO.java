package com.zzdzz.business.novel.persistence.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.zzdzz.common.persistence.entity.BaseAuditEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 素材-标签多对多关联表 DO（业务侧素材库 · init-200 §④）。
 */
@Getter
@Setter
@TableName("material_tag_relation")
public class NovelMaterialTagRelationDO extends BaseAuditEntity {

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