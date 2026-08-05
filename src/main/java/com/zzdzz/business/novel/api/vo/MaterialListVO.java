package com.zzdzz.business.novel.api.vo;

import lombok.Builder;
import lombok.Value;

import java.time.OffsetDateTime;

/**
 * 素材列表 VO。
 */
@Value
@Builder(toBuilder = true)
public class MaterialListVO {
    Long id;
    String code;
    String title;
    String type;
    Long categoryId;
    String summary;
    Long projectId;
    Short visibility;
    Short status;
    Integer useCount;
    OffsetDateTime updateTime;
}