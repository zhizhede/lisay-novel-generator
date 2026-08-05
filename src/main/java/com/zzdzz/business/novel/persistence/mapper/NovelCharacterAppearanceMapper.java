package com.zzdzz.business.novel.persistence.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zzdzz.business.novel.persistence.entity.NovelCharacterAppearanceDO;
import org.apache.ibatis.annotations.Mapper;

/**
 * 角色出场追踪 Mapper（业务侧 §3 ③.3）。
 *
 * @author P3-novel-team
 */
@Mapper
public interface NovelCharacterAppearanceMapper extends BaseMapper<NovelCharacterAppearanceDO> {
}