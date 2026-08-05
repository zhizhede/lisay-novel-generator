package com.zzdzz.business.novel.persistence.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.zzdzz.common.persistence.entity.BaseAuditEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 卷 DO（业务侧 §3 ④ · 大纲子层）。
 *
 * <p>详见 init-100-novel-tables.sql §④.1 表定义。
 *
 * <p>卷是大纲的子层结构，用于将大纲分卷管理（卷一/卷二/卷三）。
 * 章节从属于卷（或直属大纲），通过 {@code chapterStart}/{@code chapterEnd} 标记章节范围。
 */
@Getter
@Setter
@TableName("novel_volume")
public class NovelVolumeDO extends BaseAuditEntity {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 所属项目 ID */
    private Long projectId;

    /** 所属大纲 ID */
    private Long outlineId;

    /** 卷序号（项目内唯一，从 1 开始） */
    private Integer volumeNo;

    /** 卷标题 */
    private String title;

    /** 卷描述 */
    private String description;

    /** 卷起始章节号（含） */
    private Integer chapterStart;

    /** 卷结束章节号（含） */
    private Integer chapterEnd;

    /** 卷主线一句话（如"主角拜入青云宗，从外门弟子成长为核心弟子"） */
    private String mainPlot;

    /** 状态（业务状态机，0=草稿 1=已确认 2=已废弃） */
    private Short status;

    @Override
    public Long getId() {
        return id;
    }
}