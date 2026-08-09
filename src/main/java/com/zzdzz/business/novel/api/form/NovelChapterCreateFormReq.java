package com.zzdzz.business.novel.api.form;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.io.Serializable;

/**
 * 创建章节表单（client 端 CRUD，P4-now 新增）。
 *
 * <p>创建时仅允许手动录入草稿（{@code status=0}），已发布章节（{@code status=4}）
 * 不可直接修改，需走版本快照（V2 阶段补）。
 *
 * @author novel-generator
 * @since P4 CRUD (2026-08-08)
 */
@Data
public class NovelChapterCreateFormReq implements Serializable {

    @NotNull(message = "projectId 必填")
    @Min(value = 1, message = "projectId 必须大于 0")
    private Long projectId;

    /** 可选：所属卷 */
    private Long volumeId;

    /** 可选：对应细纲 ID */
    private Long chapterOutlineId;

    @NotNull(message = "chapterNo 必填")
    @Min(value = 1, message = "章号必须在 1-99999 之间")
    @Max(value = 99999, message = "章号必须在 1-99999 之间")
    private Integer chapterNo;

    @NotBlank(message = "title 必填")
    @Size(max = 256)
    private String title;

    /** 可选：手动录入的草稿正文 */
    @Size(max = 1_000_000)
    private String content;

    @Size(max = 32)
    private String currentVersionTag;
}