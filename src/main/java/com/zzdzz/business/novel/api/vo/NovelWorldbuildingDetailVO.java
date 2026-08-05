package com.zzdzz.business.novel.api.vo;

import lombok.Builder;
import lombok.Value;

import java.time.OffsetDateTime;

/**
 * 世界观详情 VO（总表）。
 */
@Value
@Builder(toBuilder = true)
public class NovelWorldbuildingDetailVO {
    Long id;
    Long projectId;
    String summary;
    String versionTag;
    Short status;
    Long createdBy;
    Long updatedBy;
    OffsetDateTime createTime;
    OffsetDateTime updateTime;
}