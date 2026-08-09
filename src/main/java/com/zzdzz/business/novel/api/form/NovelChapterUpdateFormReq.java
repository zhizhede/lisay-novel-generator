package com.zzdzz.business.novel.api.form;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.io.Serializable;

/**
 * 更新章节表单（client 端 CRUD，P4-now 新增）。
 *
 * <p>已发布章节（{@code status=4}）不可通过本接口直接修改，需走 {@code /versions} 快照。
 * Service 层会在事务内校验。
 *
 * @author novel-generator
 * @since P4 CRUD (2026-08-08)
 */
@Data
public class NovelChapterUpdateFormReq implements Serializable {

    @Size(max = 256)
    private String title;

    /** 仅 status=0/3 草稿可改 content，其他状态被 service 拒绝 */
    @Size(max = 1_000_000)
    private String content;

    @Min(value = 0, message = "字数不能小于 0")
    @Max(value = 10_000_000, message = "字数不能超过 1 千万")
    private Integer wordCount;

    /** 仅 draft 草稿可改 chapterNo */
    @Min(value = 1, message = "章号必须在 1-99999 之间")
    @Max(value = 99999, message = "章号必须在 1-99999 之间")
    private Integer chapterNo;

    private Long volumeId;

    private Long chapterOutlineId;

    /** 状态：0=草稿 3=已校对（不开放 1/2/4/5 直写） */
    @Pattern(regexp = "0|3")
    private String status;
}