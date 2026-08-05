package com.zzdzz.business.novel.persistence.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zzdzz.business.novel.persistence.entity.NovelOutlineNodeDO;
import org.apache.ibatis.annotations.Mapper;

/**
 * 大纲情节点 Mapper（业务侧 §3 ④.2）。
 *
 * @author P3-novel-team
 */
@Mapper
public interface NovelOutlineNodeMapper extends BaseMapper<NovelOutlineNodeDO> {
}