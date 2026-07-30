package com.zzdzz.business.workflow.api.vo;

import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * 工作流节点实例 VO（响应 DTO）。
 *
 * <p>含节点基本信息 + 最近一条评审 + 最近 N 条 chat 消息（懒加载，可选）。
 */
@Value
@Builder(toBuilder = true)
public class WorkflowNodeInstanceVO {
    Long id;
    Long instanceId;
    String nodeKey;
    /** 0=GENERATE 1=HUMAN 2=REVIEW */
    Short nodeType;
    String name;
    Integer seq;
    /** 0=PENDING 1=RUNNING 2=AWAITING_REVIEW 3=APPROVED 4=REJECTED 5=SKIPPED 6=COMPLETED 7=FAILED */
    Short status;
    String input;
    String output;
    String errorMessage;
    String startedAt;
    String finishedAt;
    /** 最近一条评审（V1 简化：只查最新；V2 可分页历史） */
    WorkflowNodeReviewVO latestReview;
    /** 最近 N 条 chat 消息 */
    List<WorkflowNodeChatMessageVO> recentChats;
}
