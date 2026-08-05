package com.zzdzz.business.novel.api.dto;

import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * 4 层人设·顶部元数据（P4 D-1）。
 *
 * <p>详见 [`docs/plans/p4-character-template-design.md`](../../../../../../../docs/plans/p4-character-template-design.md) §1.1。
 *
 * <p>Full / Simple / Lite 必填（Lite 仅填 characterName / blankPermission / level / sourceWork / belongsTo）。
 */
@Value
@Builder(toBuilder = true)
public class CharacterProfileMetadata {

    /** 角色名（必填） */
    String characterName;

    /**
     * 留白权限梯度（必选二选一）。
     * <ul>
     *   <li>{@code INNER_LOCKED_OUTER_LIMITED} = 内核完全锁定｜表层有限自由</li>
     *   <li>{@code INNER_ANCHORED_OUTER_OPEN} = 内核可锚定｜表层开放留白</li>
     * </ul>
     */
    CharacterProfile.BlankPermission blankPermission;

    /** 内核类型（必选二选一） */
    CharacterProfile.CoreType coreType;

    /** 作品溯源 */
    String sourceWork;

    /** 角色等级（L1=主角 L2=配角 L3=有名字群体 L4=路人） */
    CharacterProfile.CharacterLevel level;

    /** 业务分类：主角/配角/反派/工具人 */
    String characterType;

    /** 共享级别：PRIVATE / PROJECT / PUBLIC（与 material.visibility 对齐） */
    String visibility;

    /** 标签词（对接 material_tag） */
    List<String> tags;

    /** 所属团体/事务所（Lite 速填版必填） */
    String belongsTo;
}