package com.zzdzz.business.novel.api.vo;

import lombok.Builder;
import lombok.Value;

/**
 * 世界观-时间维度 VO。
 */
@Value
@Builder(toBuilder = true)
public class NovelWorldTimeVO {
    Long id;
    Long projectId;
    Long worldbuildingId;
    String eraName;
    String startYear;
    String endYear;
    String keyEvents;
    String description;
    Short status;
}