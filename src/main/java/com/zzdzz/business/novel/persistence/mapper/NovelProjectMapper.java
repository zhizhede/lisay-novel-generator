package com.zzdzz.business.novel.persistence.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zzdzz.business.novel.persistence.entity.NovelProjectDO;
import org.apache.ibatis.annotations.Mapper;

/**
 * 小说项目 Mapper。
 *
 * <p>继承 MyBatis-Plus {@link BaseMapper}，自动获得 CRUD 能力。
 * 业务侧 V1 阶段无需自定义 SQL（按 code / 按 status 查询可用 {@code QueryWrapper}）。
 */
@Mapper
public interface NovelProjectMapper extends BaseMapper<NovelProjectDO> {
}