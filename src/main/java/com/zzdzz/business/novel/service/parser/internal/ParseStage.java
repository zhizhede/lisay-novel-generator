package com.zzdzz.business.novel.service.parser.internal;

/**
 * 小说解析 - 业务阶段枚举。
 *
 * <p>对应 {@code novel_parse_job.stage} 字段（DDL init-350 §①）。
 * 阶段流转：</p>
 * <pre>
 *   PENDING ─上传─▶ UPLOADED ─切章─▶ CHAPTER_SPLIT
 *                                          │
 *                                          ├─▶ REVIEW_WAITING (30s 倒计时)
 *                                          │
 *                                          ▼ 审核通过
 *                                     CHAPTER_OUTLINE ─▶ CHARACTER_EXTRACT
 *                                                                  │
 *                                                                  ▼
 *                                                            BOOK_OUTLINE
 *                                                                  │
 *                                                                  ▼
 *                                                          COMPLETED / FAILED
 * </pre>
 *
 * @author novel-generator
 * @since 2026-08-08
 */
public enum ParseStage {

    /** 待上传（任务刚创建） */
    PENDING,

    /** 已上传（文件已落盘，尚未切章） */
    UPLOADED,

    /** 切章阶段（本地正则匹配，秒级） */
    CHAPTER_SPLIT,

    /** 切章后等待用户审核（30s 倒计时 + AI 对话框） */
    REVIEW_WAITING,

    /** 章纲生成阶段（每章 LLM + RAG top-K） */
    CHAPTER_OUTLINE,

    /** 人物抽取阶段（逐章 LLM + 跨章聚合） */
    CHARACTER_EXTRACT,

    /** 全书大纲生成阶段（聚合所有章纲 + 人物） */
    BOOK_OUTLINE,

    /** 全部完成 */
    COMPLETED,

    /** 失败 */
    FAILED;

    /**
     * 是否为终态。
     */
    public boolean isTerminal() {
        return this == COMPLETED || this == FAILED;
    }
}