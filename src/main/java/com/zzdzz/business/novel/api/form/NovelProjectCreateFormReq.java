package com.zzdzz.business.novel.api.form;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.io.Serializable;

/**
 * 创建小说项目表单。
 *
 * <p>code 是业务主键（人工设置），由 partial unique index 保证唯一性（DB 层约束）。
 *
 * <p>按 §3.6 强约束，FormReq 必须用 {@code @Data + @Valid} 可变。
 */
@Data
public class NovelProjectCreateFormReq implements Serializable {

    @NotBlank
    @Size(max = 64)
    @Pattern(regexp = "^[a-zA-Z0-9_-]+$", message = "code 仅允许字母数字下划线连字符")
    private String code;

    @NotBlank
    @Size(max = 256)
    private String title;

    @Size(max = 32)
    private String genre;

    private Long styleGuideId;

    @Min(value = 1, message = "targetChapterCount 必须 >= 1")
    private Integer targetChapterCount;

    @Min(value = 1, message = "targetWordCount 必须 >= 1")
    private Integer targetWordCount;

    @Size(max = 4096)
    private String description;
}