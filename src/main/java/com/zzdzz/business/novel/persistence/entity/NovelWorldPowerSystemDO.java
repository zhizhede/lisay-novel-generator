package com.zzdzz.business.novel.persistence.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.zzdzz.common.persistence.entity.BaseAuditEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 世界观-力量体系维度 DO（业务侧 §3 ②.6 · P4 D-3 7 维度子表 5/7）。
 *
 * <p>详见 init-100-novel-tables.sql §②.6 表定义。
 *
 * <p>承载力量体系（魔法/修真/异能/科技）的层级定义。
 * {@code tierDefinition} 存层级数组 JSON 字符串（如修真"练气→筑基→金丹→元婴→化神"）。
 */
@Getter
@Setter
@TableName("novel_world_power_system")
public class NovelWorldPowerSystemDO extends BaseAuditEntity {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 所属项目 ID */
    private Long projectId;

    /** 所属世界观总表 ID */
    private Long worldbuildingId;

    /** 体系名（如"修真体系""魔法九阶""异能觉醒度"） */
    private String systemName;

    /** 层级定义 JSON 字符串（数组，如[{tier:"练气",from:"凡人",to:"筑基",difficulty:"易"}]） */
    private String tierDefinition;

    /** 力量来源（如"天地灵气""元素亲和""基因觉醒"） */
    private String sourceRule;

    /** 体系限制（如"修真受灵根影响""魔法不能复活死者"） */
    private String restrictions;

    /** 体系描述 */
    private String description;

    /** 状态（业务状态机，0=草稿 1=已确认 2=已废弃） */
    private Short status;

    @Override
    public Long getId() {
        return id;
    }
}