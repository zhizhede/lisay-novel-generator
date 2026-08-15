package com.zzdzz.business.novel.api.form;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 细纲更新表单（业务侧 §3 ⑤）。
 *
 * @author novel-generator
 * @since P2 Day 1 (2026-08-13)
 */
@Data
public class NovelChapterOutlineUpdateFormReq {

    /** 所属卷 ID */
    @Min(1)
    private Long volumeId;

    /** 章节号 */
    @Min(1)
    @Max(99999)
    private Integer chapterNo;

    /** 章节标题 */
    @Size(max = 256)
    private String title;

    /** 一句话摘要 */
    @Size(max = 1024)
    private String summary;

    /** 冲突点 */
    @Size(max = 2048)
    private String conflict;

    /** 情感弧线 */
    @Size(max = 256)
    private String emotionArc;

    /** 关键场景 JSON */
    @Size(max = 16_384)
    private String keyScenes;

    /** 出场角色 ID JSON */
    @Size(max = 4_096)
    private String charactersMentioned;

    /** POV 角色 ID */
    @Min(1)
    private Long povCharacterId;

    /** 目标字数 */
    @Min(0)
    @Max(99_999)
    private Integer wordCountTarget;

    /** 业务版本号 */
    @Size(max = 32)
    private String versionTag;

    /** 业务状态机（直写：仅 0=草稿 / 3=已校对 允许） */
    private Short status;
}