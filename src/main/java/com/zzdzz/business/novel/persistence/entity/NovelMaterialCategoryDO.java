package com.zzdzz.business.novel.persistence.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.zzdzz.common.persistence.entity.BaseAuditEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 素材分类树 DO（业务侧素材库 · init-200 §①）。
 */
@Getter
@Setter
@TableName("material_category")
public class NovelMaterialCategoryDO extends BaseAuditEntity {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 业务 code（CHARACTER/SCENE/PLOT/...） */
    private String code;

    /** 分类名 */
    private String name;

    /** 父分类 id（NULL=根） */
    private Long parentId;

    /** 同级排序 */
    private Short sortOrder;

    /** 图标 URL */
    private String icon;

    /** 分类描述 */
    private String description;

    /** 范围：0=GLOBAL 1=PRIVATE */
    private Short scopeType;

    /** 私有分类所有者 */
    private Long ownerUserId;

    @Override
    public Long getId() {
        return id;
    }
}