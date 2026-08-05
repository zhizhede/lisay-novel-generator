package com.zzdzz.business.novel.api.vo;

import lombok.Builder;
import lombok.Value;

/**
 * 世界观-重要物品维度 VO。
 */
@Value
@Builder(toBuilder = true)
public class NovelWorldArtifactsVO {
    Long id;
    Long projectId;
    Long worldbuildingId;
    String artifactName;
    String artifactType;
    Short powerLevel;
    String currentOwner;
    String description;
    Short status;
}