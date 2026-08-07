package com.zzdzz.business.novel.persistence.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zzdzz.business.novel.persistence.entity.NovelParseChapterRagDO;
import org.apache.ibatis.annotations.Mapper;

/**
 * 章节 RAG 索引 Mapper（M1 BM25 占位 / M3 向量化升级）。
 *
 * @see NovelParseChapterRagDO
 */
@Mapper
public interface NovelParseChapterRagMapper extends BaseMapper<NovelParseChapterRagDO> {
}