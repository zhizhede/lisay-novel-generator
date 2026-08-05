package com.zzdzz.business.novel.persistence.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zzdzz.business.novel.persistence.entity.NovelWorldLocationDO;
import org.apache.ibatis.annotations.Mapper;

/**
 * 世界观-地点维度 Mapper（业务侧 §3 ②.3 · P4 D-3）。
 *
 * @author P3-novel-team
 */
@Mapper
public interface NovelWorldLocationMapper extends BaseMapper<NovelWorldLocationDO> {
}