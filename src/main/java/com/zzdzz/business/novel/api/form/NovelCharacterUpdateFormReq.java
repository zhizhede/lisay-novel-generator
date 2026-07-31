package com.zzdzz.business.novel.api.form;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.io.Serializable;

/**
 * 更新角色表单（所有字段可选，但至少传一个）。
 *
 * @author novel-generator
 * @since P3 Day 3.5 (2026-08-01)
 */
@Data
public class NovelCharacterUpdateFormReq implements Serializable {

    @Size(max = 128)
    private String name;

    @Size(max = 256)
    private String nickname;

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

    private Short isAlive;

    private Long deathChapterId;

    /** 角色状态：0=草稿 1=激活 2=生成中 3=已校对 5=生成失败 */
    private Short status;
}