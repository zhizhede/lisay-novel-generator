package com.zzdzz.business.novel.api.form;

import lombok.Data;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 创建项目请求表单。
 *
 * <p>按 §3.2.4 强约束，FormReq 用 {@code @Data + @Valid} 可变。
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

    /** 目标章节数 */
    Integer targetChapterCount;

    /** 目标总字数 */
    Integer targetWordCount;

    /** 项目描述 */
    String description;
}