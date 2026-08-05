package com.zzdzz.business.novel.persistence.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.zzdzz.common.persistence.entity.BaseAuditEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 世界观-规则维度 DO（业务侧 §3 ②.4 · P4 D-3 7 维度子表 3/7）。
 *
 * <p>详见 init-100-novel-tables.sql §②.4 表定义。
 *
 * <p>世界规则是约束剧情的硬规则（如"魔法不能复活死者""贵族不能与平民通婚"）。
 * 一致性引擎 V2 会基于 {@code priority} 做"高优先级规则触发一致性检查"。
 */
@Getter
@Setter
@TableName("novel_world_rules")
public class NovelWorldRulesDO extends BaseAuditEntity {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 所属项目 ID */
    private Long projectId;

    /** 所属世界观总表 ID */
    private Long worldbuildingId;

    /** 规则类别：物理/魔法/社会/道德 */
    private String ruleCategory;

    /** 规则标题（一句话概括） */
    private String ruleTitle;

    /** 规则内容（详细描述） */
    private String ruleContent;

    /**
     * 规则优先级（高优先级触发一致性检查）。
     * <p>0=普通 1=重要 2=硬约束（剧情必须遵守）
     */
    private Short priority;

    /** 状态（业务状态机，0=草稿 1=已确认 2=已废弃） */
    private Short status;

    @Override
    public Long getId() {
        return id;
    }
}