package com.zzdzz.business.novel.api.form;

import lombok.Data;

import jakarta.validation.constraints.Size;

import java.io.Serializable;

/**
 * 更新小说项目表单。
 *
 * <p>code 是业务主键，不允许修改（修改 code 等同于创建新项目，违反数据完整性）。
 * id 由路径参数提供，不在此处。
 *
 * <p>按 §3.6 强约束，FormReq 必须用 {@code @Data + @Valid} 可变。
 */
@Data
public class NovelProjectUpdateFormReq implements Serializable {

    @Size(max = 256)
    private String title;

    @Size(max = 32)
    private String genre;

    private Long styleGuideId;

    private Integer targetChapterCount;

    private Integer targetWordCount;

    @Size(max = 4096)
    private String description;

    /**
     * 业务状态（0=草稿 1=生成中 2=已生成 3=已校对 4=已发布 5=生成失败）。
     * 状态流转受约束（详见 NOVEL_INVALID_STATUS_TRANSITION），非法流转会抛 6201。
     */
    private Short status;
}