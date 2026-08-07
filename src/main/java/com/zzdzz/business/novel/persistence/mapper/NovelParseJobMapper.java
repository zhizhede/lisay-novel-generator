package com.zzdzz.business.novel.persistence.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zzdzz.business.novel.persistence.entity.NovelParseJobDO;
import org.apache.ibatis.annotations.Mapper;

/**
 * 解析任务 Mapper。
 *
 * <p>标准 CRUD 用 {@link BaseMapper}；复杂查询（按项目 + 状态、统计总数等）写在
 * 对应 Service 的 {@code LambdaQueryWrapper} 里，避免 Mapper 接口爆炸。
 *
 * @see NovelParseJobDO
 */
@Mapper
public interface NovelParseJobMapper extends BaseMapper<NovelParseJobDO> {
}