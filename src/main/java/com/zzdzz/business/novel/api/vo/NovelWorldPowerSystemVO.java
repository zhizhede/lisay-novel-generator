package com.zzdzz.business.novel.api.vo;

import lombok.Builder;
import lombok.Value;

/**
 * 世界观-力量体系维度 VO。
 */
@Value
@Builder(toBuilder = true)
public class NovelWorldPowerSystemVO {
    Long id;
    Long projectId;
    Long worldbuildingId;
    String systemName;
    String tierDefinition;
    String sourceRule;
    String restrictions;
    String description;
    Short status;
}