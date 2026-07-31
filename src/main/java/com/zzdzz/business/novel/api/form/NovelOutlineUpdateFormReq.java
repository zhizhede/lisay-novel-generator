package com.zzdzz.business.novel.api.form;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.io.Serializable;

/**
 * 更新大纲表单（所有字段可选）。
 *
 * @author novel-generator
 * @since P3 Day 3.5 (2026-08-01)
 */
@Data
public class NovelOutlineUpdateFormReq implements Serializable {

    @Size(max = 256)
    private String title;

    @Size(max = 4096)
    private String summary;

    @Pattern(regexp = "tree|flat")
    private String structureType;

    @Min(1)
    private Integer totalChapters;

    @Min(0)
    private Integer totalVolumes;

    private String versionTag;

    /** 大纲状态：0=草稿 1=生成中 2=已生成 3=已校对 4=已发布 5=生成失败 */
    private Short status;
}