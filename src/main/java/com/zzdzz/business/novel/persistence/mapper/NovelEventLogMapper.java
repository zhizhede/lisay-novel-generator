package com.zzdzz.business.novel.persistence.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zzdzz.business.novel.persistence.entity.NovelEventLogDO;
import org.apache.ibatis.annotations.Mapper;

/**
 * 业务事件审计日志 Mapper（P3-now 2026-07-26 新增）。
 *
 * <p>继承 MyBatis-Plus {@link BaseMapper}，自动获得 CRUD 能力。
 * 当前 V1 阶段无需自定义 SQL（{@code @AuditEvent} 切面只调 insert）。
 *
 * <p>未来 V2 报表查询（按项目 / 按事件类型 / 按时间段聚合）可在此扩展自定义方法。
 */
@Mapper
public interface NovelEventLogMapper extends BaseMapper<NovelEventLogDO> {
}