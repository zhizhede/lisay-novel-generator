package com.zzdzz.business.novel.api.form;

import lombok.Data;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 创建项目请求表单。
 *
 * <p>按 §3.2.4 强约束，FormReq 用 {@code @Data + @Valid} 可变。
 *
 * <p>P4 CRUD 阶段补全数字字段范围校验（深度防御，前端规则仅作交互提示）。
 */
@Data
public class NovelProjectCreateFormReq {

    /** 项目代码（项目内唯一） */
    @NotBlank(message = "项目代码不能为空")
    @Size(max = 64)
    String code;

    /** 项目标题 */
    @NotBlank(message = "项目标题不能为空")
    @Size(max = 128)
    String title;

    /** 题材：玄幻/都市/科幻/历史/古风/西幻/悬疑 */
    @NotBlank(message = "题材不能为空")
    String genre;

    /** 风格指南 ID（关联 ai_skill_definition） */
    Long styleGuideId;

    /** 目标章节数（1-9999） */
    @Min(value = 1, message = "目标章节数必须在 1-9999 之间")
    @Max(value = 9999, message = "目标章节数必须在 1-9999 之间")
    Integer targetChapterCount;

    /** 目标总字数（1000-9_999_999） */
    @Min(value = 1000, message = "目标字数必须在 1000-9,999,999 之间")
    @Max(value = 9_999_999, message = "目标字数必须在 1000-9,999,999 之间")
    Integer targetWordCount;

    /** 项目描述 */
    @Size(max = 4096)
    String description;
}