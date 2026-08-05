package com.zzdzz.business.novel.api.dto;

import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * 4 层人设·拓展可选模块（P4 D-1 §1.1 + D-8 T-1 修复）。
 *
 * <p>所有拓展默认关闭（{@code enabled = false}），按角色需要启用。
 *
 * <p>六个拓展模块：
 * <ol>
 *   <li>{@link MultiIdentity}：多身份切换</li>
 *   <li>{@link CognitiveBiasExtension}：认知偏差（A 眼中 B ≠ B 真实）</li>
 *   <li>{@link MirrorLink}：镜像关系（基础相似选择不同）</li>
 *   <li>{@link EvolutionTimelineNode}：可演化内核·演化时间表（修复 T-1）</li>
 *   <li>{@link GroupRuleOverride}：外部强约束豁免</li>
 *   <li>{@link ValueConflict}：理智 vs 本能长期拉扯</li>
 * </ol>
 */
@Value
@Builder(toBuilder = true)
public class CharacterProfileExtensions {

    /** 拓展 1：多身份切换 */
    MultiIdentity multiIdentity;

    /** 拓展 2：角色认知偏差 */
    CognitiveBiasExtension cognitiveBias;

    /** 拓展 3：镜像关系 */
    MirrorLink mirrorLink;

    /** 拓展 4：可演化内核·演化时间表（修复 T-1） */
    List<EvolutionTimelineNode> evolutionTimeline;

    /** 拓展 5：外部强约束豁免 */
    GroupRuleOverride groupRuleOverride;

    /** 拓展 6：理智 vs 本能长期拉扯 */
    ValueConflict valueConflict;

    /**
     * 拓展 1：多身份切换（间谍/潜伏者）。
     */
    @Value
    @Builder(toBuilder = true)
    public static class MultiIdentity {
        boolean enabled;
        List<Identity> identities;

        @Value
        @Builder(toBuilder = true)
        public static class Identity {
            String name;
            String trigger;
            String switchRule;
        }
    }

    /**
     * 拓展 2：角色认知偏差（A 眼中的 B ≠ B 真实）。
     */
    @Value
    @Builder(toBuilder = true)
    public static class CognitiveBiasExtension {
        boolean enabled;
        List<ViewerPerception> viewers;

        @Value
        @Builder(toBuilder = true)
        public static class ViewerPerception {
            String fromCharacter;
            String perception;
        }
    }

    /**
     * 拓展 3：镜像关系（基础/境遇相似，选择不同）。
     */
    @Value
    @Builder(toBuilder = true)
    public static class MirrorLink {
        boolean enabled;
        String linkedCharacter;
        String mirrorAxis;
        String divergencePoint;
    }

    /**
     * 拓展 4：可演化内核·演化时间表节点（修复 T-1）。
     */
    @Value
    @Builder(toBuilder = true)
    public static class EvolutionTimelineNode {
        String eventId;
        Integer chapterNo;
        String oldCoreSummary;
        String newCoreSummary;
        String triggerCondition;
    }

    /**
     * 拓展 5：外部强约束豁免（群体规则覆盖）。
     */
    @Value
    @Builder(toBuilder = true)
    public static class GroupRuleOverride {
        boolean enabled;
        String scenario;
        String overrideRule;
    }

    /**
     * 拓展 6：理智 vs 本能长期拉扯。
     */
    @Value
    @Builder(toBuilder = true)
    public static class ValueConflict {
        boolean enabled;
        String rationalBelief;
        String emotionalInstinct;
        String longTermTension;
    }
}