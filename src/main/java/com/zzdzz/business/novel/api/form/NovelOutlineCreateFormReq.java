package com.zzdzz.business.novel.api.form;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.io.Serializable;

/**
 * 创建大纲表单。
 *
 * @author novel-generator
 * @since P3 Day 3.5 (2026-08-01)
 */
@Data
public class NovelOutlineCreateFormReq implements Serializable {

    @NotNull
    private Long projectId;

    @NotBlank
    @Size(max = 256)
    private String title;

    @Size(max = 4096)
    private String summary;

    /** 结构类型：tree=卷→章 / flat=平铺 */
    @Pattern(regexp = "tree|flat")
    private String structureType;

    @Min(1)
    private Integer totalChapters;

    @Min(0)
    private Integer totalVolumes;
}