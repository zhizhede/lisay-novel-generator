package com.zzdzz.business.novel.persistence.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zzdzz.business.novel.persistence.entity.NovelParseChapterDO;
import org.apache.ibatis.annotations.Mapper;

/**
 * 解析章节 Mapper。
 *
 * @see NovelParseChapterDO
 */
@Mapper
public interface NovelParseChapterMapper extends BaseMapper<NovelParseChapterDO> {
}