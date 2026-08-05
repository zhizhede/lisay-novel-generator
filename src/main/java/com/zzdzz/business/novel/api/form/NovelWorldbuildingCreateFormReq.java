package com.zzdzz.business.novel.api.form;

import lombok.Data;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * 创建世界观请求表单。
 */
@Data
public class NovelWorldbuildingCreateFormReq {

    @NotNull(message = "projectId 必填")
    String projectId;

    @NotBlank(message = "summary 不能为空")
    String summary;

    /** 业务版本号（v1/v2/v3） */
    String versionTag;
}