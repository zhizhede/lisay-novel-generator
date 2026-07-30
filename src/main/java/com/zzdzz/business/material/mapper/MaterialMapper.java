package com.zzdzz.business.material.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zzdzz.business.material.entity.MaterialDO;
import org.apache.ibatis.annotations.Mapper;

/**
 * 素材主表 Mapper（V1 阶段，BaseMapper 已够用）。
 *
 * <p>V2 阶段若出现复杂查询（如全文搜索 + 标签联表），升级为 xml 自定义 SQL。
 */
@Mapper
public interface MaterialMapper extends BaseMapper<MaterialDO> {
}
