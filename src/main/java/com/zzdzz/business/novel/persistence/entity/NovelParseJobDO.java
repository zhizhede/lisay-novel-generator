package com.zzdzz.business.novel.persistence.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.zzdzz.common.persistence.entity.BaseAuditEntity;
import lombok.Getter;
import lombok.Setter;

import java.time.OffsetDateTime;

/**
 * 小说解析任务主表 DO（init-350）。
 *
 * <p>一次 TXT 导入 = 一个 {@code NovelParseJobDO}，承载 4 阶段流水线状态机：
 * <pre>
 *   PENDING ──上传──▶ UPLOADED ──切章──▶ CHAPTER_SPLIT ──章纲──▶ CHAPTER_OUTLINE
 *                          │                                            │
 *                          └──────────────────────────────┐             ▼
 *                                                          ▼  CHARACTER_EXTRACT
 *                                                          │
 *                                                          ▼
 *                                                       BOOK_OUTLINE
 *                                                          │
 *                                                          ▼
 *                                                       COMPLETED / FAILED
 * </pre>
 *
 * <p>{@code stage} 是业务阶段，{@code status} 是任务总状态（见 {@code NovelConstants.STATUS_*}）。
 * {@code currentChapterIndex} 用于断线续传：任务中断后从该字段恢复。
 * {@code config} / {@code resultSummary} 是 JSONB 字段，Java 侧用 String 存序列化字符串。
 *
 * @see <a href="../../../../../../../../resources/db/init/init-350-novel-parse-tables.sql">init-350 §①</a>
 */
@Getter
@Setter
@TableName("novel_parse_job")
public class NovelParseJobDO extends BaseAuditEntity {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 关联项目 id */
    private Long projectId;

    /** 原文件名（如 "《凡人修仙传》.txt"） */
    private String fileName;

    /** 文件大小（字节） */
    private Long fileSize;

    /** 文件编码（UTF-8/GBK/...） */
    private String fileEncoding;

    /** 文件 SHA-256（去重/校验） */
    private String fileSha256;

    /** 切章总数（动态更新） */
    private Integer totalChapters;

    /** 估算字数 */
    private Integer totalCharacters;

    /**
     * 业务阶段：PENDING / UPLOADED / CHAPTER_SPLIT / CHAPTER_OUTLINE /
     * CHARACTER_EXTRACT / BOOK_OUTLINE / COMPLETED / FAILED
     */
    private String stage;

    /**
     * 任务总状态：0=待开始 1=进行中 2=已完成 3=暂停 4=失败 5=已取消
     */
    private Short status;

    /** 总进度 0-100 */
    private Short progress;

    /** 当前阶段（断线重放） */
    private String currentStage;

    /** 当前处理到的章节序号（断线续传） */
    private Integer currentChapterIndex;

    /** 业务错误码（如 NOVEL_PARSE_GENERATION_FAILED） */
    private String errorCode;

    /** 错误详情 */
    private String errorMessage;

    /** 用户配置 JSONB（maxChapters / timeoutSec / llmModelId / enableRag / ...） */
    private String config;

    /** 结果摘要 JSONB（characterCount / outlineCount / bookOutlineGenerated） */
    private String resultSummary;

    /** 任务开始时间 */
    private OffsetDateTime startTime;

    /** 任务结束时间 */
    private OffsetDateTime endTime;

    @Override
    public Long getId() {
        return id;
    }
}