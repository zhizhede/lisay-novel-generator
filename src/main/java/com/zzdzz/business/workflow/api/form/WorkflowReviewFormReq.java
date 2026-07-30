package com.zzdzz.business.workflow.api.form;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 节点评审 FormReq（请求 DTO）。
 *
 * <p>按规范 §3.2.3 FormReq 用 @Data + @Valid。
 */
@Data
public class WorkflowReviewFormReq {

    /** 0=APPROVED 1=REJECTED 2=REQUEST_CHANGES */
    @NotNull(message = "decision 不能为空")
    private Short decision;

    /** 评审意见（可缺省） */
    private String comment;
}
