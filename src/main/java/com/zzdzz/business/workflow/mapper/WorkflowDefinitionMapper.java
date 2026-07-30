package com.zzdzz.business.workflow.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zzdzz.business.workflow.entity.WorkflowDefinitionDO;
import org.apache.ibatis.annotations.Mapper;

/**
 * 工作流定义 Mapper（V1 阶段，BaseMapper 已够用）。
 */
@Mapper
public interface WorkflowDefinitionMapper extends BaseMapper<WorkflowDefinitionDO> {
}
