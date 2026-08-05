package com.zzdzz.business.novel.persistence.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zzdzz.business.novel.persistence.entity.NovelMaterialTagRelationDO;
import org.apache.ibatis.annotations.Mapper;

/**
 * 素材-标签多对多关联表 Mapper（业务侧素材库）。
 */
@Mapper
public interface NovelMaterialTagRelationMapper extends BaseMapper<NovelMaterialTagRelationDO> {
}