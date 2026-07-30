package com.zzdzz.business.workflow.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zzdzz.business.workflow.entity.WorkflowNodeInstanceDO;
import org.apache.ibatis.annotations.Mapper;

/**
 * 工作流节点实例 Mapper。
 */
@Mapper
public interface WorkflowNodeInstanceMapper extends BaseMapper<WorkflowNodeInstanceDO> {
}
