package com.zzdzz.business.novel.persistence.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zzdzz.business.novel.persistence.entity.NovelWorldArtifactsDO;
import org.apache.ibatis.annotations.Mapper;

/**
 * 世界观-重要物品维度 Mapper（业务侧 §3 ②.8 · P4 D-3）。
 *
 * @author P3-novel-team
 */
@Mapper
public interface NovelWorldArtifactsMapper extends BaseMapper<NovelWorldArtifactsDO> {
}