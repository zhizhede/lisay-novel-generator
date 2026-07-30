package com.zzdzz.business.workflow.api.vo;

import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * 工作流实例详情 VO（响应 DTO）。
 *
 * <p>含 instance 基本信息 + 所有节点实例列表（含每个节点的最近评审 / 最近 N 条 chat）。
 */
@Value
@Builder(toBuilder = true)
public class WorkflowInstanceDetailVO {
    Long id;
    Long definitionId;
    String definitionCode;
    String definitionVersion;
    Long projectId;
    String name;
    /** 0=RUNNING 1=PAUSED 2=COMPLETED 3=FAILED 4=CANCELED */
    Short status;
    String currentNodeKey;
    /** 节点间共享上下文 JSONB */
    String context;
    Long startedBy;
    String startedAt;
    String finishedAt;
    String errorMessage;
    /** 节点实例列表（按 seq 排序） */
    List<WorkflowNodeInstanceVO> nodes;
    /** 完整 chat 消息列表（按时间排序） */
    List<WorkflowNodeChatMessageVO> chats;
    String createTime;
    String updateTime;
}
