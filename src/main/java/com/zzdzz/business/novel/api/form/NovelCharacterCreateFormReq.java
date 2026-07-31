package com.zzdzz.business.novel.api.form;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.io.Serializable;

/**
 * 创建角色表单。
 *
 * <p>按 §3.6 强约束，FormReq 必须用 {@code @Data + @Valid} 可变。
 *
 * @author novel-generator
 * @since P3 Day 3.5 (2026-08-01)
 */
@Data
public class NovelCharacterCreateFormReq implements Serializable {

    @NotNull
    private Long projectId;

    @NotBlank
    @Size(max = 128)
    private String name;

    @Size(max = 256)
    private String nickname;

    @NotNull
    @Min(1) @Max(4)
    private Short characterType;

    @Size(max = 2048)
    private String appearance;

    @Size(max = 2048)
    private String personality;

    @Size(max = 1024)
    private String speechStyle;

    @Size(max = 4096)
    private String background;

    @Size(max = 1024)
    private String motivation;

    @Size(max = 2048)
    private String arcSummary;
}