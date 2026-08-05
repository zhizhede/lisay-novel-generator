package com.zzdzz.business.novel.persistence.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.zzdzz.common.persistence.entity.BaseAuditEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 角色出场追踪 DO（业务侧 §3 ③.3）。
 *
 * <p>详见 init-100-novel-tables.sql §③.3 表定义。
 *
 * <p>追踪每个角色在每章/每个细纲的出场情况。
 * <ul>
 *   <li>{@code chapterOutlineId} 非空：细纲层出场（计划）</li>
 *   <li>{@code chapterId} 非空：实际章节出场（追溯）</li>
 *   <li>{@code roleInChapter}：出场角色在章节中的角色（POV / 配角 / 路人 / 旁白提及）</li>
 * </ul>
 *
 * <p>用于"群像出场间隔监控"（每个角色不能断章太久）。
 */
@Getter
@Setter
@TableName("novel_character_appearance")
public class NovelCharacterAppearanceDO extends BaseAuditEntity {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 所属项目 ID */
    private Long projectId;

    /** 出场角色 ID */
    private Long characterId;

    /** 所属细纲 ID（细纲层出场） */
    private Long chapterOutlineId;

    /** 所属章节 ID（实际章节出场） */
    private Long chapterId;

    /** 章节内角色定位：POV / SUPPORTING / MENTIONED / CAMEO */
    private String roleInChapter;

    /** 出场频次（同一章中重复出现次数，1=仅出场一次） */
    private Integer appearanceCount;

    /** 状态（业务状态机，0=草稿 1=已确认 2=已废弃） */
    private Short status;

    @Override
    public Long getId() {
        return id;
    }
}