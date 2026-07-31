package com.zzdzz.business.novel.api.vo;

import lombok.Builder;
import lombok.Value;

import java.time.OffsetDateTime;

/**
 * 角色列表 VO（精简字段，不含大文本）。
 *
 * <p>按 §3.6 强约束，VO 必须用 {@code @Value + @Builder(toBuilder = true)} 不可变。
 *
 * @author novel-generator
 * @since P3 Day 3.5 (2026-08-01)
 */
@Value
@Builder(toBuilder = true)
public class NovelCharacterListVO {
    Long id;
    Long projectId;
    String name;
    String nickname;
    /** 角色类型：1=主角 2=配角 3=反派 4=工具人 */
    Short characterType;
    Short status;
    OffsetDateTime createTime;
    OffsetDateTime updateTime;
}