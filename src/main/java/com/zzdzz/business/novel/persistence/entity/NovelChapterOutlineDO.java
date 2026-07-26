package com.zzdzz.business.novel.persistence.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.zzdzz.common.persistence.entity.BaseAuditEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 章节细纲 DO（业务侧 §3 ⑤）。
 *
 * <p>详见 init-100-novel-tables.sql §⑤ 表定义。
 *
 * <p>关键 JSONB 字段：
 * <ul>
 *   <li>{@code key_scenes}：关键场景数组 [{scene, location, characters, action, transition}]</li>
 *   <li>{@code characters_mentioned}：出场角色 ID 列表 [1, 5, 8]</li>
 * </ul>
 *
 * <p>Java 侧用 {@link String} 存（已 JSON 序列化），后续 RAG 阶段补 {@code JsonbTypeHandler}。
 */
@Getter
@Setter
@TableName("novel_chapter_outline")
public class NovelChapterOutlineDO extends BaseAuditEntity {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 所属项目 ID */
    private Long projectId;

    /** 所属大纲 ID */
    private Long outlineId;

    /** 所属卷 ID（可空，全局情节点） */
    private Long volumeId;

    /** 章节号（项目内全局唯一） */
    private Integer chapterNo;

    /** 章节标题 */
    private String title;

    /** 一句话摘要 */
    private String summary;

    /** 冲突点（本章核心冲突） */
    private String conflict;

    /** 情感弧线（如"平静→紧张→爆发→释然"） */
    private String emotionArc;

    /** 关键场景 JSON 字符串 */
    private String keyScenes;

    /** 出场角色 ID 列表 JSON 字符串 */
    private String charactersMentioned;

    /** POV 角色 ID */
    private Long povCharacterId;

    /** 目标字数 */
    private Integer wordCountTarget;

    /** 业务版本号（v1/v2/v3） */
    private String versionTag;

    /** 细纲状态（业务状态机，0-5） */
    private Short status;

    /** 生成失败错误信息 */
    private String errorMessage;

    @Override
    public Long getId() {
        return id;
    }
}