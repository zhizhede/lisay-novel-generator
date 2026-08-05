package com.zzdzz.business.novel.persistence.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.zzdzz.common.persistence.entity.BaseAuditEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 世界观-组织/势力维度 DO（业务侧 §3 ②.5 · P4 D-3 7 维度子表 4/7）。
 *
 * <p>详见 init-100-novel-tables.sql §②.5 表定义。
 *
 * <p>承载项目中的组织/势力（宗门/商会/王朝/异能组织）。
 * {@code alignment} 字段存阵营倾向（正序/守序/中立/混乱/逆反），用于角色立场判断。
 */
@Getter
@Setter
@TableName("novel_world_organizations")
public class NovelWorldOrganizationsDO extends BaseAuditEntity {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 所属项目 ID */
    private Long projectId;

    /** 所属世界观总表 ID */
    private Long worldbuildingId;

    /** 组织名（如"青云宗""圣庭骑士团""黑市商会"） */
    private String orgName;

    /** 组织类型：宗门/王朝/商会/异能组织/秘密结社 */
    private String orgType;

    /** 首领名 */
    private String leaderName;

    /** 成员规模 */
    private String memberCount;

    /** 阵营倾向（守序善良/守序中立/守序邪恶/混乱善良/混乱中立/混乱邪恶/绝对中立/中立善良/中立邪恶） */
    private String alignment;

    /** 组织描述 */
    private String description;

    /** 状态（业务状态机，0=草稿 1=已确认 2=已废弃） */
    private Short status;

    @Override
    public Long getId() {
        return id;
    }
}