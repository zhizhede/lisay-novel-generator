package com.zzdzz.business.material.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zzdzz.business.material.entity.MaterialCategoryDO;
import org.apache.ibatis.annotations.Mapper;

/**
 * 素材分类 Mapper（V1 阶段，BaseMapper 已够用）。
 */
@Mapper
public interface MaterialCategoryMapper extends BaseMapper<MaterialCategoryDO> {
}
