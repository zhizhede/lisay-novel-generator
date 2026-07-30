package com.zzdzz.business.material.api.form;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 创建素材分类 FormReq（请求 DTO）。
 *
 * <p>按规范 §3.2.3 FormReq 用 @Data + @Valid。
 */
@Data
public class MaterialCategoryCreateFormReq {

    @NotBlank(message = "code 不能为空")
    @Size(max = 64, message = "code 长度 ≤ 64")
    private String code;

    @NotBlank(message = "name 不能为空")
    @Size(max = 128, message = "name 长度 ≤ 128")
    private String name;

    /** 父分类 id（NULL=根） */
    private Long parentId;

    /** 同级排序（默认 0） */
    private Short sortOrder = 0;

    /** 图标 URL */
    private String icon;

    /** 描述 */
    private String description;
}
