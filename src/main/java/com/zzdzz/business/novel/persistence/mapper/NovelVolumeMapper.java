package com.zzdzz.business.novel.persistence.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zzdzz.business.novel.persistence.entity.NovelVolumeDO;
import org.apache.ibatis.annotations.Mapper;

/**
 * 卷 Mapper（业务侧 §3 ④.1）。
 *
 * @author P3-novel-team
 */
@Mapper
public interface NovelVolumeMapper extends BaseMapper<NovelVolumeDO> {
}