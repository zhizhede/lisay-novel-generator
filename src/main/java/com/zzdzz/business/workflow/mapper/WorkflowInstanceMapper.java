package com.zzdzz.business.workflow.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zzdzz.business.workflow.entity.WorkflowInstanceDO;
import org.apache.ibatis.annotations.Mapper;

/**
 * 工作流实例 Mapper。
 */
@Mapper
public interface WorkflowInstanceMapper extends BaseMapper<WorkflowInstanceDO> {
}
