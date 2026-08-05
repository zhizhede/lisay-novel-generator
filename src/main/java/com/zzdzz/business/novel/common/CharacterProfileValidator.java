package com.zzdzz.business.novel.common;

import com.zzdzz.business.novel.api.dto.CharacterProfile;
import com.zzdzz.business.novel.api.dto.CharacterProfile.BlankPermission;
import com.zzdzz.business.novel.api.dto.CharacterProfile.CoreType;
import com.zzdzz.business.novel.api.dto.CharacterProfile.CharacterLevel;
import com.zzdzz.business.novel.api.dto.CharacterProfile.TemplateLevel;
import com.zzdzz.business.novel.api.dto.CharacterProfileExtensions;
import com.zzdzz.business.novel.api.dto.CharacterProfileMetadata;
import com.zzdzz.common.exception.BizException;
import com.zzdzz.common.result.ResultCode;
import lombok.experimental.UtilityClass;

import java.util.List;

/**
 * 4 层人设结构校验器（P4 D-6 + D-8）。
 *
 * <p>设计文档：[`docs/plans/p4-character-template-design.md`](../../../../../../../docs/plans/p4-character-template-design.md)
 *
 * <p><b>三重硬校验</b>：
 * <ol>
 *   <li>Schema 层硬校验（DTO 字段注解）</li>
 *   <li><b>本类硬校验</b>（写作禁令 5-6 条 + 演化时间表联动 + 模板级别与字段对齐）</li>
 *   <li>反向校验 Skill（{@code character.profile.validate.v1}）</li>
 * </ol>
 *
 * <p><b>修复缺陷</b>：
 * <ul>
 *   <li>T-2：写作禁令 5-6 条硬校验（Full 模板）</li>
 *   <li>T-1：演化时间表与 coreType 联动（STATIC 必须空，EVOLVING 可空可非空）</li>
 * </ul>
 *
 * <p>违反任一校验抛 {@link BizException} → {@code NOVEL_CHARACTER_PROFILE_INVALID} 错误码。
 *
 * @author P4-novel-team
 */
@UtilityClass
public class CharacterProfileValidator {

    // Full 模板写作禁令硬约束（修复 T-2）
    private static final int FULL_PROHIBITION_MIN = 5;
    private static final int FULL_PROHIBITION_MAX = 6;

    // Simple 模板写作禁令软约束
    private static final int SIMPLE_PROHIBITION_MIN = 3;
    private static final int SIMPLE_PROHIBITION_MAX = 5;

    /**
     * 全量校验。
     *
     * @param profile 4 层人设聚合根
     * @throws BizException 校验失败，错误码 {@link ResultCode#NOVEL_CHARACTER_PROFILE_INVALID}
     */
    public static void validate(CharacterProfile profile) {
        if (profile == null) {
            throw new BizException(ResultCode.NOVEL_CHARACTER_PROFILE_INVALID, "角色卡不能为空");
        }
        if (profile.getTemplateLevel() == null) {
            throw new BizException(ResultCode.NOVEL_CHARACTER_PROFILE_INVALID, "template_level 不能为空（Full/Simple/Lite 必选一）");
        }
        validateMetadata(profile.getMetadata(), profile.getTemplateLevel());
        validateWritingProhibitions(profile);
        validateEvolutionTimeline(profile);
        validateTemplateFieldsAligned(profile);
    }

    /**
     * 顶部元数据校验。
     */
    private static void validateMetadata(CharacterProfileMetadata meta, TemplateLevel level) {
        if (meta == null) {
            throw new BizException(ResultCode.NOVEL_CHARACTER_PROFILE_INVALID, "metadata 必填");
        }
        if (isBlank(meta.getCharacterName())) {
            throw new BizException(ResultCode.NOVEL_CHARACTER_PROFILE_INVALID, "character_name 必填");
        }
        if (meta.getBlankPermission() == null) {
            throw new BizException(ResultCode.NOVEL_CHARACTER_PROFILE_INVALID,
                "blank_permission 必填（INNER_LOCKED_OUTER_LIMITED 或 INNER_ANCHORED_OUTER_OPEN）");
        }
        if (meta.getCoreType() == null) {
            throw new BizException(ResultCode.NOVEL_CHARACTER_PROFILE_INVALID,
                "core_type 必填（STATIC 或 EVOLVING）");
        }
        if (meta.getLevel() == null) {
            throw new BizException(ResultCode.NOVEL_CHARACTER_PROFILE_INVALID, "level 必填（L1/L2/L3/L4）");
        }
        if (isBlank(meta.getSourceWork())) {
            throw new BizException(ResultCode.NOVEL_CHARACTER_PROFILE_INVALID, "source_work 必填（作品溯源）");
        }
        // Lite 模板必须填 belongsTo（速填版群体归属）
        if (level == TemplateLevel.Lite && isBlank(meta.getBelongsTo())) {
            throw new BizException(ResultCode.NOVEL_CHARACTER_PROFILE_INVALID,
                "Lite 模板 belongsTo 必填（速填版需标注所属团体/事务所）");
        }
    }

    /**
     * 写作禁令数量硬校验（修复 T-2）。
     * <ul>
     *   <li>Full：5-6 条（min=5 max=6）</li>
     *   <li>Simple：3-5 条</li>
     *   <li>Lite：不要求</li>
     * </ul>
     */
    private static void validateWritingProhibitions(CharacterProfile profile) {
        TemplateLevel level = profile.getTemplateLevel();
        List<String> prohibitions = profile.getWritingProhibitions();

        switch (level) {
            case Full -> {
                if (prohibitions == null) {
                    throw new BizException(ResultCode.NOVEL_CHARACTER_PROFILE_INVALID,
                        "Full 模板 writing_prohibitions 必填（5-6 条）");
                }
                int size = prohibitions.size();
                if (size < FULL_PROHIBITION_MIN || size > FULL_PROHIBITION_MAX) {
                    throw new BizException(ResultCode.NOVEL_CHARACTER_PROFILE_INVALID,
                        String.format("Full 模板 writing_prohibitions 必须 %d-%d 条，当前 %d 条",
                            FULL_PROHIBITION_MIN, FULL_PROHIBITION_MAX, size));
                }
                for (int i = 0; i < prohibitions.size(); i++) {
                    if (isBlank(prohibitions.get(i))) {
                        throw new BizException(ResultCode.NOVEL_CHARACTER_PROFILE_INVALID,
                            "writing_prohibitions[" + i + "] 不能为空");
                    }
                }
            }
            case Simple -> {
                if (prohibitions != null) {
                    int size = prohibitions.size();
                    if (size < SIMPLE_PROHIBITION_MIN || size > SIMPLE_PROHIBITION_MAX) {
                        throw new BizException(ResultCode.NOVEL_CHARACTER_PROFILE_INVALID,
                            String.format("Simple 模板 writing_prohibitions 必须 %d-%d 条，当前 %d 条",
                                SIMPLE_PROHIBITION_MIN, SIMPLE_PROHIBITION_MAX, size));
                    }
                }
            }
            case Lite -> {
                // Lite 不要求，可空
            }
        }
    }

    /**
     * 演化时间表联动校验（修复 T-1）。
     * <ul>
     *   <li>coreType = STATIC：evolution_timeline 必须为空数组或 null</li>
     *   <li>coreType = EVOLVING：evolution_timeline 可空可非空</li>
     * </ul>
     */
    private static void validateEvolutionTimeline(CharacterProfile profile) {
        CharacterProfileExtensions ext = profile.getExtensions();
        if (ext == null) {
            return;
        }
        List<CharacterProfileExtensions.EvolutionTimelineNode> timeline = ext.getEvolutionTimeline();
        if (timeline == null || timeline.isEmpty()) {
            return;
        }
        if (profile.getMetadata().getCoreType() == CoreType.STATIC) {
            throw new BizException(ResultCode.NOVEL_CHARACTER_PROFILE_INVALID,
                "core_type=STATIC 时 evolution_timeline 必须为空数组（演化时间表仅 EVOLVING 可用）");
        }
        // EVOLVING 时节点字段校验
        for (int i = 0; i < timeline.size(); i++) {
            var node = timeline.get(i);
            if (isBlank(node.getEventId())) {
                throw new BizException(ResultCode.NOVEL_CHARACTER_PROFILE_INVALID,
                    "evolution_timeline[" + i + "].event_id 必填");
            }
            if (node.getChapterNo() == null || node.getChapterNo() <= 0) {
                throw new BizException(ResultCode.NOVEL_CHARACTER_PROFILE_INVALID,
                    "evolution_timeline[" + i + "].chapter_no 必须 > 0");
            }
            if (isBlank(node.getOldCoreSummary()) || isBlank(node.getNewCoreSummary())) {
                throw new BizException(ResultCode.NOVEL_CHARACTER_PROFILE_INVALID,
                    "evolution_timeline[" + i + "] old/new core summary 必填");
            }
        }
    }

    /**
     * 模板级别与字段对齐校验（Lite 字段不能与 Full 字段混填）。
     */
    private static void validateTemplateFieldsAligned(CharacterProfile profile) {
        TemplateLevel level = profile.getTemplateLevel();

        if (level == TemplateLevel.Lite) {
            // Lite 不应该有 5 层全填
            if (profile.getExternalImpression() != null
                || profile.getInnerCore() != null
                || profile.getBehaviorRules() != null) {
                throw new BizException(ResultCode.NOVEL_CHARACTER_PROFILE_INVALID,
                    "Lite 模板不应填 external_impression / inner_core / behavior_rules（用 function_tags + must_have_reactions）");
            }
            // Lite 必须填 functionTags 或 mustHaveReactions（速填 A）或 groupDescription（速填 B）
            boolean hasFunctionTags = profile.getFunctionTags() != null && !profile.getFunctionTags().isEmpty();
            boolean hasMustReactions = profile.getMustHaveReactions() != null && !profile.getMustHaveReactions().isEmpty();
            boolean hasGroupDescription = !isBlank(profile.getGroupDescription());
            if (!hasFunctionTags && !hasMustReactions && !hasGroupDescription) {
                throw new BizException(ResultCode.NOVEL_CHARACTER_PROFILE_INVALID,
                    "Lite 模板必须填 function_tags 或 must_have_reactions（速填 A）或 group_description（速填 B）");
            }
        } else {
            // Full/Simple 不应该用 Lite 字段
            if (profile.getFunctionTags() != null || profile.getMustHaveReactions() != null
                || !isBlank(profile.getGroupDescription())) {
                throw new BizException(ResultCode.NOVEL_CHARACTER_PROFILE_INVALID,
                    "Full/Simple 模板不应使用 Lite 专用字段（function_tags / must_have_reactions / group_description）");
            }
            // Full/Simple 必须填 inner_core（深层恒定内核）
            if (profile.getInnerCore() == null) {
                throw new BizException(ResultCode.NOVEL_CHARACTER_PROFILE_INVALID,
                    level + " 模板 inner_core 必填（深层恒定内核）");
            }
            // 必须填 detail_pool
            if (profile.getDetailPool() == null) {
                throw new BizException(ResultCode.NOVEL_CHARACTER_PROFILE_INVALID,
                    level + " 模板 detail_pool 必填");
            }
        }
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }
}