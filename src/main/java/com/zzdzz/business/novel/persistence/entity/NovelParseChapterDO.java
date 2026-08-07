package com.zzdzz.business.novel.persistence.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.zzdzz.common.persistence.entity.BaseAuditEntity;
import lombok.Getter;
import lombok.Setter;

import java.time.OffsetDateTime;

/**
 * 小说解析 - 切章后的章节记录 DO（init-350）。
 *
 * <p>流式分片切章后的每一章记录。{@code chapterIndex} 全任务唯一（从 1 开始）。
 * {@code outlineStatus} 与 {@code outlineContent} 独立：切章后等"30s 倒计时"审核 → 用户确认
 * → 才批量调 LLM 生成章纲。
 *
 * <p>{@code reviewStatus} 跟踪用户审核动作（APPROVE / MERGE / SPLIT / RENAME / DELETE），
 * {@code reviewRemark} 记录用户与 AI 对话框的指令内容。
 *
 * @see <a href="../../../../../../../../resources/db/init/init-350-novel-parse-tables.sql">init-350 §②</a>
 */
@Getter
@Setter
@TableName("novel_parse_chapter")
public class NovelParseChapterDO extends BaseAuditEntity {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 关联解析任务 id */
    private Long jobId;

    /** 章节序号（任务内唯一，从 1 开始） */
    private Integer chapterIndex;

    /** 章节标题（如 "第一章 少年张三丰"） */
    private String chapterTitle;

    /** 章节正文（精简版，用于回看 / 章纲上下文） */
    private String chapterContent;

    /** 字数 */
    private Integer charCount;

    /** 起始偏移（字节） */
    private Long startOffset;

    /** 结束偏移（字节） */
    private Long endOffset;

    /** 是否用户手动修改（0=否 1=是） */
    private Short userModified;

    /** 章纲生成状态：0=待生成 1=生成中 2=已完成 3=失败 */
    private Short outlineStatus;

    /** 章纲内容（Markdown） */
    private String outlineContent;

    /** 章纲生成完成时间 */
    private OffsetDateTime outlineGeneratedTime;

    /** 章纲生成失败原因 */
    private String outlineError;

    /** 关联章纲 material.id（material.type=CHAPTER_OUTLINE，M2.3 引入） */
    private Long outlineId;

    /** 审核状态：0=待审核 1=已审核 2=已修改 */
    private Short reviewStatus;

    /** 审核时间 */
    private OffsetDateTime reviewTime;

    /** 审核动作：APPROVE / MERGE / SPLIT / RENAME / DELETE */
    private String reviewAction;

    /** 审核备注（用户对话内容） */
    private String reviewRemark;

    @Override
    public Long getId() {
        return id;
    }
}