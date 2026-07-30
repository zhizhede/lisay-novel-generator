package com.zzdzz.business.workflow.api.vo;

import lombok.Builder;
import lombok.Value;

/**
 * 工作流节点对话消息 VO（响应 DTO，不可变值对象）。
 */
@Value
@Builder(toBuilder = true)
public class WorkflowNodeChatMessageVO {
    Long id;
    Long nodeInstanceId;
    Long instanceId;
    /** 0=USER 1=ASSISTANT 2=SYSTEM */
    Short role;
    String content;
    String toolCalls;
    String toolCallId;
    String createTime;
}
