package com.zzdzz.business.novel.api.form;

import lombok.Data;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

import java.io.Serializable;

/**
 * 更新小说项目表单。
 *
 * <p>code 是业务主键，不允许修改（修改 code 等同于创建新项目，违反数据完整性）。
 * id 由路径参数提供，不在此处。
 *
 * <p>按 §3.6 强约束，FormReq 必须用 {@code @Data + @Valid} 可变。
 *
 * <p>P4 CRUD 阶段补全数字字段范围校验（深度防御）。
 */
@Data
public class NovelProjectUpdateFormReq implements Serializable {

    @Size(max = 256)
    private String title;

    @Size(max = 32)
    private String genre;

    private Long styleGuideId;

    /** 目标章节数（1-9999），null 表示不改 */
    @Min(value = 1, message = "目标章节数必须在 1-9999 之间")
    @Max(value = 9999, message = "目标章节数必须在 1-9999 之间")
    private Integer targetChapterCount;

    /** 目标总字数（1000-9_999_999），null 表示不改 */
    @Min(value = 1000, message = "目标字数必须在 1000-9,999,999 之间")
    @Max(value = 9_999_999, message = "目标字数必须在 1000-9,999,999 之间")
    private Integer targetWordCount;

    @Size(max = 4096)
    private String description;

    /**
     * 业务状态（0=草稿 1=生成中 2=已生成 3=已校对 4=已发布 5=生成失败）。
     * 状态流转受约束（详见 NOVEL_INVALID_STATUS_TRANSITION），非法流转会抛 6201。
     */
    private Short status;
}