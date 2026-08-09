package com.zzdzz.business.novel.api.form;

import lombok.Data;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.List;

/**
 * 创建素材请求表单。
 *
 * <p>P4 CRUD 阶段补全 projectId 校验。
 */
@Data
public class MaterialCreateFormReq {

    @NotBlank(message = "code 必填")
    String code;

    @NotBlank(message = "title 必填")
    String title;

    /** 类型（CHARACTER/SCENE/PLOT/...） */
    @NotBlank(message = "type 必填")
    String type;

    Long categoryId;

    String summary;

    String content;

    /** payload JSON 字符串 */
    String payload;

    /** keywords JSON 字符串 */
    String keywords;

    String sourceType;

    String sourceRef;

    /** 所属项目 ID（P4 补：可选，但若填必须 >0） */
    @Min(value = 1, message = "projectId 必须大于 0")
    Long projectId;

    /** 可见性：0=PRIVATE 1=PROJECT 2=PUBLIC */
    Short visibility;

    /** 标签 id 列表（多对多） */
    List<Long> tagIds;
}