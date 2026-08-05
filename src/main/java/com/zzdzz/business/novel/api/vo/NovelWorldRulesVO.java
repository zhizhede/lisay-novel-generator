package com.zzdzz.business.novel.api.vo;

import lombok.Builder;
import lombok.Value;

/**
 * 世界观-规则维度 VO。
 */
@Value
@Builder(toBuilder = true)
public class NovelWorldRulesVO {
    Long id;
    Long projectId;
    Long worldbuildingId;
    String ruleCategory;
    String ruleTitle;
    String ruleContent;
    Short priority;
    Short status;
}