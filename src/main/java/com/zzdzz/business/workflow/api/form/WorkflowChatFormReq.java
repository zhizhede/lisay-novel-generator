package com.zzdzz.business.workflow.api.form;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 节点对话 FormReq（请求 DTO）。
 *
 * <p>按规范 §3.2.3 FormReq 用 @Data + @Valid。
 */
@Data
public class WorkflowChatFormReq {

    /** 用户消息内容 */
    @NotBlank(message = "content 不能为空")
    private String content;
}
