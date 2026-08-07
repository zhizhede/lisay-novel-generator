package com.zzdzz.business.novel.persistence.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zzdzz.business.novel.persistence.entity.NovelParseCharacterDO;
import org.apache.ibatis.annotations.Mapper;

/**
 * 解析人物 Mapper。
 *
 * @see NovelParseCharacterDO
 */
@Mapper
public interface NovelParseCharacterMapper extends BaseMapper<NovelParseCharacterDO> {
}