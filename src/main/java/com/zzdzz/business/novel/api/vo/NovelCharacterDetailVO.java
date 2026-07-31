package com.zzdzz.business.novel.api.vo;

import lombok.Builder;
import lombok.Value;

import java.time.OffsetDateTime;

/**
 * 角色详情 VO（含全部字段，含 appearance / personality 等大字段）。
 *
 * <p>按 §3.6 强约束，VO 必须用 {@code @Value + @Builder(toBuilder = true)} 不可变。
 *
 * @author novel-generator
 * @since P3 Day 3.5 (2026-08-01)
 */
@Value
@Builder(toBuilder = true)
public class NovelCharacterDetailVO {
    Long id;
    Long projectId;
    String name;
    String nickname;
    /** 角色类型：1=主角 2=配角 3=反派 4=工具人 */
    Short characterType;
    String appearance;
    String personality;
    String speechStyle;
    String background;
    String motivation;
    String arcSummary;
    /** 0=已死 1=存活 */
    Short isAlive;
    Long deathChapterId;
    /** 角色状态：0=草稿 1=激活 2=生成中 3=已校对 5=生成失败 */
    Short status;
    Long createdBy;
    Long updatedBy;
    OffsetDateTime createTime;
    OffsetDateTime updateTime;
}