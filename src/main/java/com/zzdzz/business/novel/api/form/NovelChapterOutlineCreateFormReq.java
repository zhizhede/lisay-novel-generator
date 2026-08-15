package com.zzdzz.business.novel.api.form;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 细纲创建表单（业务侧 §3 ⑤）。
 *
 * <p>对应表 {@code novel_chapter_outline}。
 *
 * <p>字段约束（与 NovelOutlineCreateFormReq / NovelChapterCreateFormReq 一致）：
 * <ul>
 *   <li>{@code projectId + outlineId} 必须且关联真实</li>
 *   <li>{@code chapterNo} 项目内全局唯一（{@code uk_novel_chapter_outline_project_no_version} 兜底）</li>
 *   <li>{@code title} 必填 256</li>
 * </ul>
 *
 * <p>P2-now 补漏（2026-08-13）：之前客户端一键 AI 生成向导通过 chapter 创建间接触发细纲，
 * RAG 上下文会丢失。补 client 端 CRUD 端点后，前端可以直接 {@code createMyChapterOutline}。
 *
 * @author novel-generator
 * @since P2 Day 1 (2026-08-13)
 */
@Data
public class NovelChapterOutlineCreateFormReq {

    /** 所属项目 ID */
    @NotNull
    @Min(1)
    private Long projectId;

    /** 所属大纲 ID */
    @NotNull
    @Min(1)
    private Long outlineId;

    /** 所属卷 ID（可空，全局情节点） */
    @Min(1)
    private Long volumeId;

    /** 章节号（项目内全局唯一，1-99999） */
    @NotNull
    @Min(1)
    @Max(99999)
    private Integer chapterNo;

    /** 章节标题 */
    @NotBlank
    @Size(max = 256)
    private String title;

    /** 一句话摘要 */
    @Size(max = 1024)
    private String summary;

    /** 冲突点（本章核心冲突） */
    @Size(max = 2048)
    private String conflict;

    /** 情感弧线（如"平静→紧张→爆发→释然"） */
    @Size(max = 256)
    private String emotionArc;

    /** 关键场景 JSON 字符串 */
    @Size(max = 16_384)
    private String keyScenes;

    /** 出场角色 ID 列表 JSON 字符串 */
    @Size(max = 4_096)
    private String charactersMentioned;

    /** POV 角色 ID */
    @Min(1)
    private Long povCharacterId;

    /** 目标字数 */
    @Min(0)
    @Max(99_999)
    private Integer wordCountTarget;

    /** 业务版本号（v1/v2/v3，默认 v1） */
    @Size(max = 32)
    private String versionTag;
}