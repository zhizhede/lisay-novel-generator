package com.zzdzz.business.novel.persistence.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.zzdzz.common.persistence.entity.BaseAuditEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 大纲 meta DO（业务侧 §3 ④ 大纲树形结构的最顶层）。
 *
 * <p>详见 init-100-novel-tables.sql §④.1 表定义。
 *
 * <p>关联结构：
 * <ul>
 *   <li>{@code novel_volume}：卷（中间层）</li>
 *   <li>{@code novel_outline_node}：情节点（贯穿大纲）</li>
 * </ul>
 */
@Getter
@Setter
@TableName("novel_outline")
public class NovelOutlineDO extends BaseAuditEntity {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 所属项目 ID */
    private Long projectId;

    /** 大纲标题（如"主线大纲"/"暗线大纲"） */
    private String title;

    /** 大纲总摘要（1-2 段） */
    private String summary;

    /** 结构类型（tree=卷→章 / flat=平铺） */
    private String structureType;

    /** 总章节数 */
    private Integer totalChapters;

    /** 总卷数 */
    private Integer totalVolumes;

    /** 业务版本号（v1/v2/v3） */
    private String versionTag;

    /**
     * 大纲状态（业务状态机）。
     * <ul>
     *   <li>0=草稿</li>
     *   <li>1=生成中</li>
     *   <li>2=已生成</li>
     *   <li>3=已校对</li>
     *   <li>4=已发布</li>
     *   <li>5=生成失败（详见 errorMessage）</li>
     * </ul>
     */
    private Short status;

    /** 生成失败错误信息（status=5 时填） */
    private String errorMessage;

    @Override
    public Long getId() {
        return id;
    }
}