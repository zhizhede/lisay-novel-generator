package com.zzdzz.business.novel.api.vo;

import lombok.Builder;
import lombok.Value;

/**
 * 世界观-地点维度 VO。
 */
@Value
@Builder(toBuilder = true)
public class NovelWorldLocationVO {
    Long id;
    Long projectId;
    Long worldbuildingId;
    String locationName;
    String locationType;
    Long parentId;
    String description;
    String climate;
    String population;
    Short status;
}