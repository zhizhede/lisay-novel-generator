package com.zzdzz.business.novel.api.dto;

import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * 4 层人设结构化 DTO（P4 D-1 · 主聚合根）。
 *
 * <p>设计文档：[`docs/plans/p4-character-template-design.md`](../../../../../../../docs/plans/p4-character-template-design.md)
 *
 * <p><b>三级模板</b>：
 * <ul>
 *   <li>{@link TemplateLevel#Full Full}：5 层全填 + 元数据 + 写作禁令 5-6 条 + 验收标准 + 8 项全局规则 + 6 拓展可选全开</li>
 *   <li>{@link TemplateLevel#Simple Simple}：元数据 + 5 层简化 + 写作禁令 3-5 条 + 简版验收</li>
 *   <li>{@link TemplateLevel#Lite Lite}：速填版，仅元数据 + function_tags / must_have_reactions（数组，修复 T-3）</li>
 * </ul>
 *
 * <p><b>信息优先级（不可逆）</b>：深层恒定内核 > 行为逻辑机制 > 表层公开展现 > 附属补充设定
 *
 * <p><b>与 storage 对接</b>：本 DTO 通过 Jackson 序列化/反序列化为 JSON 字符串，
 * 存储到 {@code material.payload JSONB} 字段（{@code category = CHARACTER}），
 * 不新建 character_template 表（调研报告 §4.1 建议）。
 *
 * <p>按 §3.2.4 强约束，本 DTO 用 {@code @Value + @Builder(toBuilder = true)} 不可变。
 */
@Value
@Builder(toBuilder = true)
public class CharacterProfile {

    // ========== 模板级别 ==========
    TemplateLevel templateLevel;

    // ========== 顶部元数据（Full/Simple/Lite 必填）==========
    CharacterProfileMetadata metadata;

    // ========== 1. 外人印象（表层公开展现，Lite 不填）==========
    ExternalImpression externalImpression;

    // ========== 2. 真实底色（深层恒定内核，Lite 不填）==========
    InnerCore innerCore;

    // ========== 3. 行为规则（Lite 不填）==========
    BehaviorRules behaviorRules;

    // ========== 4. 细节素材库（Full/Simple 必填，Lite 用 mustHaveReactions 替代）==========
    DetailPool detailPool;

    // ========== 5. 写作禁令（Full: 5-6 条硬约束，Simple: 3-5 条，Lite: 不填）==========
    List<String> writingProhibitions;

    // ========== 配套测试验收标准（Full/Simple 填，Lite 不填）==========
    AcceptanceCriteria acceptanceCriteria;

    // ========== 拓展可选模块（默认全关，按需启用）==========
    CharacterProfileExtensions extensions;

    // ========== 顶层群像关系引用（D-4，独立存储）==========
    List<Long> relationshipRefs;

    List<Long> cognitiveBiasRefs;

    // ========== Lite 速填版专用字段 ==========
    /** Lite 速填版基本功能标签 */
    List<String> functionTags;

    /** Lite 速填版必有反应（数组化，修复 T-3） */
    List<String> mustHaveReactions;

    /** Lite 群体版群体描述 */
    String groupDescription;

    /** Lite 群体版标签词 */
    List<String> tagWords;

    /** Lite 群体版反应模板 */
    String reactionTemplate;

    // ========== 嵌套枚举与结构 ==========

    /** 模板级别枚举（D-5 三级模板） */
    public enum TemplateLevel {
        /** Full：5 层全填 + 拓展可选全开 */
        Full,
        /** Simple：5 层简化 + 拓展全关 */
        Simple,
        /** Lite：速填版（速填 A / 速填 B） */
        Lite
    }

    /** 留白权限梯度（必选二选一） */
    public enum BlankPermission {
        /** 内核完全锁定｜表层有限自由（标准青年角色，如天满光、和泉三月） */
        INNER_LOCKED_OUTER_LIMITED,
        /** 内核可锚定｜表层开放留白（假面人格角色，如 HiMERU、百、Figaro） */
        INNER_ANCHORED_OUTER_OPEN
    }

    /** 内核类型（决定是否启用演化时间表） */
    public enum CoreType {
        /** 静态内核：不演化，evolution_timeline 必须为空 */
        STATIC,
        /** 可演化内核：可用 evolution_timeline 字段 */
        EVOLVING
    }

    /** 角色等级（L1=主角 L2=配角 L3=有名字群体 L4=路人） */
    public enum CharacterLevel {
        L1, L2, L3, L4
    }

    /** 1. 外人印象 */
    @Value
    @Builder(toBuilder = true)
    public static class ExternalImpression {
        String generalDemeanor;
        List<String> viewDifferences;
        List<String> constraints;
    }

    /** 2. 真实底色 */
    @Value
    @Builder(toBuilder = true)
    public static class InnerCore {
        String ultimateFear;
        String ultimateDesire;
        String selfIdentityMechanism;
        List<String> constraints;
    }

    /** 3. 行为规则（4 件套 + 外力临时状态） */
    @Value
    @Builder(toBuilder = true)
    public static class BehaviorRules {
        String defaultBehavior;
        List<String> triggerConditions;
        String triggeredResponse;
        List<String> releaseConditions;
        String externalForcedState;
    }

    /** 4. 细节素材库 */
    @Value
    @Builder(toBuilder = true)
    public static class DetailPool {
        List<String> mandatoryLinkedDetails;
        List<String> casualDecorativeDetails;
    }

    /** 验收标准 */
    @Value
    @Builder(toBuilder = true)
    public static class AcceptanceCriteria {
        List<String> pass;
        List<String> failWarning;
    }
}