package com.zzdzz.business.novel.api.vo;

import lombok.Builder;
import lombok.Value;

/**
 * 世界观-种族维度 VO。
 */
@Value
@Builder(toBuilder = true)
public class NovelWorldRacesVO {
    Long id;
    Long projectId;
    Long worldbuildingId;
    String raceName;
    String traits;
    String lifespan;
    String homeland;
    String description;
    Short status;
}