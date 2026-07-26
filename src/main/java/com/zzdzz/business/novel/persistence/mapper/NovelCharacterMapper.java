package com.zzdzz.business.novel.persistence.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zzdzz.business.novel.persistence.entity.NovelCharacterDO;
import org.apache.ibatis.annotations.Mapper;

/**
 * 角色 Mapper。
 *
 * <p>继承 MyBatis-Plus {@link BaseMapper}，自动获得 CRUD 能力。
 */
@Mapper
public interface NovelCharacterMapper extends BaseMapper<NovelCharacterDO> {
}