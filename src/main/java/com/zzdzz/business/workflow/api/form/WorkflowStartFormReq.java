package com.zzdzz.business.workflow.api.form;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 启动工作流实例 FormReq（请求 DTO）。
 *
 * <p>按规范 §3.2.3 FormReq 用 @Data + @Valid。
 */
@Data
public class WorkflowStartFormReq {

    /** 工作流定义 code（如 novel-outline-workflow） */
    @NotBlank(message = "definitionCode 不能为空")
    private String definitionCode;

    /** 实例名（可缺省，使用定义默认名 + 时间戳） */
    private String name;

    /** 关联业务项目 id（可缺省 = 独立任务） */
    private Long projectId;

    /** 启动上下文 JSONB（V1 简化：直接传字符串） */
    private String context;

    /** scopeType 仅用于选 PRIVATE 定义时（可缺省 = GLOBAL） */
    private Short scopeType;

    /** PRIVATE 定义时必填 */
    private Long ownerUserId;
}
