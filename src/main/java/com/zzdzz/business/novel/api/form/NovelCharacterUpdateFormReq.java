package com.zzdzz.business.novel.api.form;

import com.zzdzz.business.novel.api.dto.CharacterProfile;
import lombok.Data;

/**
 * 更新角色请求表单（P4 · 含 4 层人设结构）。
 */
@Data
public class NovelCharacterUpdateFormReq {

    /** 昵称 */
    String nickname;

    /** 角色类型 */
    Short characterType;

    /** 外貌描述（兼容旧字段） */
    String appearance;

    /** 性格描述（兼容旧字段） */
    String personality;

    /** 说话方式（兼容旧字段） */
    String speechStyle;

    /** 背景故事（兼容旧字段） */
    String background;

    /** 角色动机（兼容旧字段） */
    String motivation;

    /** 成长弧线摘要（兼容旧字段） */
    String arcSummary;

    /** P4 4 层人设结构（可选） */
    CharacterProfile profile;
}