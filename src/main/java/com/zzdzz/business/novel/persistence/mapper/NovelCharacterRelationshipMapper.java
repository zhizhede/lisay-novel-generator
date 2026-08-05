package com.zzdzz.business.novel.persistence.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zzdzz.business.novel.persistence.entity.NovelCharacterRelationshipDO;
import org.apache.ibatis.annotations.Mapper;

/**
 * 角色关系 Mapper（业务侧 §3 ③.2 · P4 D-4）。
 *
 * @author P3-novel-team
 */
@Mapper
public interface NovelCharacterRelationshipMapper extends BaseMapper<NovelCharacterRelationshipDO> {
}