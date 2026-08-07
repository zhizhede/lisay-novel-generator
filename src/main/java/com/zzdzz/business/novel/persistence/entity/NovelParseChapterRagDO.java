package com.zzdzz.business.novel.persistence.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.zzdzz.common.persistence.entity.BaseAuditEntity;
import lombok.Getter;
import lombok.Setter;

import java.time.OffsetDateTime;

/**
 * 小说解析 - 章节 RAG 索引 DO（init-350）。
 *
 * <p>每个章节切分为若干 {@code chunk}（默认每 chunk 500 字，可配置），
 * 用于在章纲生成、人物提取等 LLM 调用时提供"前文摘要"上下文，避免超长上下文截断。
 *
 * <p>M1 阶段：用 BM25 占位，{@code chunkTokens} 存分词结果 JSON 数组，
 * 内存里建倒排索引用于快速检索；{@code vectorStatus = 1 (BM25)}。
 *
 * <p>M3 阶段：{@code chunkEmbedding BYTEA} 改 {@code vector(1024)}，用 pgvector 余弦相似度检索；
 * {@code vectorStatus = 2 (EMBEDDED)}。
 *
 * @see <a href="../../../../../../../../resources/db/init/init-350-novel-parse-tables.sql">init-350 §⑤</a>
 */
@Getter
@Setter
@TableName("novel_parse_chapter_rag")
public class NovelParseChapterRagDO extends BaseAuditEntity {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 关联解析任务 id */
    private Long jobId;

    /** 关联章节 id */
    private Long chapterId;

    /** 分片序号（章节内，从 0 开始） */
    private Integer chunkIndex;

    /** 分片文本（用于回看 + 检索命中后回填上下文） */
    private String chunkText;

    /** 分词结果 JSON 数组（BM25 term 列表） */
    private String chunkTokens;

    /** 分片字数 */
    private Integer charCount;

    /** 分词词项数 */
    private Integer tokenCount;

    /** 向量状态：0=未索引 1=BM25 已索引 2=已向量化 3=失败 */
    private Short vectorStatus;

    /** 最后一次索引时间 */
    private OffsetDateTime lastIndexedTime;

    @Override
    public Long getId() {
        return id;
    }
}