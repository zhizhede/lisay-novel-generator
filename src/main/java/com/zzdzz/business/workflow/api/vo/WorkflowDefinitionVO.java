package com.zzdzz.business.workflow.api.vo;

import lombok.Builder;
import lombok.Value;

/**
 * 工作流定义 VO（响应 DTO，不可变值对象）。
 *
 * <p>按规范 §3.2.4 VO 用 @Value + @Builder(toBuilder=true) 不可变。
 */
@Value
@Builder(toBuilder = true)
public class WorkflowDefinitionVO {
    Long id;
    String code;
    String name;
    /** 业务版本号（如 1.0.0） */
    String defVersion;
    String description;
    /** JSONB 字符串（前端按需解析） */
    String nodeConfig;
    /** 0=DRAFT 1=PUBLISHED 2=DEPRECATED */
    Short status;
    Short scopeType;
    Long ownerUserId;
    String createTime;
    String updateTime;
}
