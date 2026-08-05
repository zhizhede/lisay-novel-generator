package com.zzdzz.business.novel.api.vo;

import lombok.Builder;
import lombok.Value;

/**
 * 世界观-组织维度 VO。
 */
@Value
@Builder(toBuilder = true)
public class NovelWorldOrganizationsVO {
    Long id;
    Long projectId;
    Long worldbuildingId;
    String orgName;
    String orgType;
    String leaderName;
    String memberCount;
    String alignment;
    String description;
    Short status;
}