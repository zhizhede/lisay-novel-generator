package com.zzdzz.business.novel.persistence.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.zzdzz.common.persistence.entity.BaseAuditEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 素材标签 DO（业务侧素材库 · init-200 §③）。
 */
@Getter
@Setter
@TableName("material_tag")
public class NovelMaterialTagDO extends BaseAuditEntity {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 业务 code（英文 slug） */
    private String code;

    /** 标签名 */
    private String name;

    /** 标签色（#FF0000） */
    private String color;

    /** 描述 */
    private String description;

    /** 标签被使用次数 */
    private Integer useCount;

    /** 范围：0=GLOBAL 1=PROJECT 2=PRIVATE */
    private Short scopeType;

    @Override
    public Long getId() {
        return id;
    }
}