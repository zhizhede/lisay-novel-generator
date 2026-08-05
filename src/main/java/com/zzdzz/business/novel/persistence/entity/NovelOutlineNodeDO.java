package com.zzdzz.business.novel.persistence.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.zzdzz.common.persistence.entity.BaseAuditEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 大纲情节点 DO（业务侧 §3 ④ · 大纲细化层）。
 *
 * <p>详见 init-100-novel-tables.sql §④.2 表定义。
 *
 * <p>情节点是大纲树形结构中的叶子节点（卷→情节点→细纲→章节）。
 * 通过 {@code parentNodeId} 自引用构建树形层级（情节点可嵌套子情节点）。
 */
@Getter
@Setter
@TableName("novel_outline_node")
public class NovelOutlineNodeDO extends BaseAuditEntity {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 所属项目 ID */
    private Long projectId;

    /** 所属大纲 ID */
    private Long outlineId;

    /** 所属卷 ID（可空，全局情节点） */
    private Long volumeId;

    /** 父情节点 ID（自引用，树形层级） */
    private Long parentNodeId;

    /** 情节点顺序（在同一父节点下的排序） */
    private Integer nodeOrder;

    /** 情节点标题 */
    private String title;

    /** 情节点类型：起/承/转/合/高潮/伏笔/转折 */
    private String nodeType;

    /** 情节点描述 */
    private String description;

    /** 预计章节号（该情节点预计展开到第几章） */
    private Integer expectedChapter;

    /** 状态（业务状态机，0=草稿 1=已确认 2=已废弃） */
    private Short status;

    @Override
    public Long getId() {
        return id;
    }
}