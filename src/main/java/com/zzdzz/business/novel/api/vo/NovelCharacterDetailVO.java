package com.zzdzz.business.novel.api.vo;

import com.zzdzz.business.novel.api.dto.CharacterProfile;
import lombok.Data;

/**
 * 角色详情 VO（含 4 层人设结构）。
 */
@Data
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