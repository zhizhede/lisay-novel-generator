package com.zzdzz.business.workflow.api.vo;

import lombok.Builder;
import lombok.Value;

/**
 * 工作流节点评审 VO（响应 DTO，不可变值对象）。
 */
@Value
@Builder(toBuilder = true)
public class WorkflowNodeReviewVO {
    Long id;
    Long nodeInstanceId;
    Long instanceId;
    /** 0=APPROVED 1=REJECTED 2=REQUEST_CHANGES */
    Short decision;
    String comment;
    Long reviewerId;
    String reviewerName;
    String reviewedAt;
}
