package com.zzdzz.business.novel.persistence.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zzdzz.business.novel.persistence.entity.NovelChapterVersionDO;
import org.apache.ibatis.annotations.Mapper;

/**
 * 章节版本快照 Mapper。
 */
@Mapper
public interface NovelChapterVersionMapper extends BaseMapper<NovelChapterVersionDO> {
}