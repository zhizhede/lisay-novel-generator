package com.zzdzz.business.novel.api.vo;

import lombok.Builder;
import lombok.Value;

import java.time.OffsetDateTime;

/**
 * 项目列表 VO（精简字段，不含 description 等大字段，避免列表过宽）。
 *
 * <p>按 §3.6 强约束，VO 必须用 {@code @Value + @Builder(toBuilder = true)} 不可变。
 */
@Value
@Builder(toBuilder = true)
public class NovelProjectListVO {
    Long id;
    String code;
    String title;
    String genre;
    Long styleGuideId;
    Integer targetChapterCount;
    Integer targetWordCount;
    /** 业务状态：0=草稿 1=生成中 2=已生成 3=已校对 4=已发布 5=生成失败（与 NovelConstants 一致） */
    Short status;
    OffsetDateTime createTime;
    OffsetDateTime updateTime;
}