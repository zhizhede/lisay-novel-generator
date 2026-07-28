package com.zzdzz.ai.persistence.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zzdzz.ai.persistence.entity.ChatSessionDO;
import org.apache.ibatis.annotations.Mapper;

/**
 * ChatSession Mapper（P3 Day 3 client-ui 持久化，2026-07-29）。
 */
@Mapper
public interface ChatSessionMapper extends BaseMapper<ChatSessionDO> {
}