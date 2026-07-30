package com.zzdzz.business.material.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zzdzz.business.material.entity.MaterialTagRelationDO;
import org.apache.ibatis.annotations.Mapper;

/**
 * 素材-标签多对多关联 Mapper。
 */
@Mapper
public interface MaterialTagRelationMapper extends BaseMapper<MaterialTagRelationDO> {
}
