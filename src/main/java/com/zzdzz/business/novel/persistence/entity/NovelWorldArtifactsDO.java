package com.zzdzz.business.novel.persistence.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.zzdzz.common.persistence.entity.BaseAuditEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 世界观-重要物品维度 DO（业务侧 §3 ②.8 · P4 D-3 7 维度子表 7/7）。
 *
 * <p>详见 init-100-novel-tables.sql §②.8 表定义。
 *
 * <p>承载重要物品/神器/图腾/信物（与 material 类目 ITEM/MAGIC_SCROLL/WEAPON 对接）。
 */
@Getter
@Setter
@TableName("novel_world_artifacts")
public class NovelWorldArtifactsDO extends BaseAuditEntity {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 所属项目 ID */
    private Long projectId;

    /** 所属世界观总表 ID */
    private Long worldbuildingId;

    /** 物品名（如"诛仙剑""圣杯""九阴真经"） */
    private String artifactName;

    /** 物品类型：武器/神器/灵宝/卷轴/丹药/法器 */
    private String artifactType;

    /** 力量等级（0=凡物 1=灵器 2=法宝 3=神器） */
    private Short powerLevel;

    /** 当前持有者（角色名） */
    private String currentOwner;

    /** 物品描述 */
    private String description;

    /** 状态（业务状态机，0=草稿 1=已确认 2=已废弃） */
    private Short status;

    @Override
    public Long getId() {
        return id;
    }
}