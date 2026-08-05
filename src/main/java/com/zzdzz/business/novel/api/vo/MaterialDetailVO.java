package com.zzdzz.business.novel.api.vo;

import lombok.Builder;
import lombok.Value;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * 素材详情 VO（含标签列表）。
 */
@Value
@Builder(toBuilder = true)
public class MaterialDetailVO {
    Long id;
    String code;
    String title;
    String type;
    Long categoryId;
    String summary;
    String content;
    String payload;
    String keywords;
    String sourceType;
    String sourceRef;
    Long projectId;
    Short visibility;
    Short status;
    Integer useCount;
    OffsetDateTime lastUsedTime;
    OffsetDateTime createTime;
    OffsetDateTime updateTime;
    List<MaterialTagVO> tags;
}