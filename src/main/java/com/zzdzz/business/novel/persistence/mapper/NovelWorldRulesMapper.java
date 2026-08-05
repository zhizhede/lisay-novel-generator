package com.zzdzz.business.novel.persistence.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zzdzz.business.novel.persistence.entity.NovelWorldRulesDO;
import org.apache.ibatis.annotations.Mapper;

/**
 * 世界观-规则维度 Mapper（业务侧 §3 ②.4 · P4 D-3）。
 *
 * @author P3-novel-team
 */
@Mapper
public interface NovelWorldRulesMapper extends BaseMapper<NovelWorldRulesDO> {
}