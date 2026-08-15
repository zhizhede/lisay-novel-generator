package com.zzdzz.business.novel.api.vo;

import lombok.Builder;
import lombok.Value;

import java.time.OffsetDateTime;

/**
 * 项目详情 VO（含全部字段，含 description 等大字段）。
 *
 * <p>按 §3.6 强约束，VO 必须用 {@code @Value + @Builder(toBuilder = true)} 不可变。
 */
@Value
@Builder(toBuilder = true)
public class NovelProjectDetailVO {
    Long id;
    String code;
    String title;
    String genre;
    Long styleGuideId;
    Integer targetChapterCount;
    Integer targetWordCount;
    String description;
    /** 业务状态：0=草稿 1=生成中 2=已生成 3=已校对 4=已发布 5=生成失败 */
    Short status;
    Long createdBy;
    Long updatedBy;
    OffsetDateTime createTime;
    OffsetDateTime updateTime;
    /**
     * 乐观锁版本号（BaseAuditEntity.version）。
     * 前端做冲突提示用 —— UPDATE 携带 version=0 时如果 DB 中已>0 会被 MyBatis-Plus
     * OptimisticLockerInnerInterceptor 自动拦截并抛 {@code OPTIMISTIC_LOCK(3001)}。
     */
    Integer version;
}