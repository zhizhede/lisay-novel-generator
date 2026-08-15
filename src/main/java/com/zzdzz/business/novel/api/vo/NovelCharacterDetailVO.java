package com.zzdzz.business.novel.api.vo;

import com.zzdzz.business.novel.api.dto.CharacterProfile;
import lombok.Builder;
import lombok.Value;

/**
 * 角色详情 VO（含 4 层人设结构）。
 *
 * <p>P4 修复 §3.6 强约束：{@code @Data → @Value @Builder(toBuilder = true)}（不可变 VO）。
 * {@link CharacterProfile} 是 DTO 类（{@code @Data}），由 Lombok builder 嵌套构造兼容。
 *
 * @author novel-generator
 * @since P4 (2026-08-15)
 */
@Value
@Builder(toBuilder = true)
public class NovelCharacterDetailVO {
    Long id;
    Long projectId;
    String name;
    String nickname;
    Short characterType;
    String appearance;
    String personality;
    String speechStyle;
    String background;
    String motivation;
    String arcSummary;
    Short isAlive;
    Long deathChapterId;
    Short status;

    /**
     * P4 4 层人设结构（从 JSONB 字段反序列化）。
     * <p>可能为 null（旧数据未填写 profile 字段时）。
     */
    CharacterProfile profile;
}