package com.zzdzz.business.novel.api.form;

import com.zzdzz.business.novel.api.dto.CharacterProfile;
import lombok.Data;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 创建角色请求表单（P4 · 含 4 层人设结构）。
 *
 * <p>P4 CRUD 阶段修复：projectId 由 {@code String} 修正为 {@code Long}，
 * characterType 加范围校验。
 */
@Data
public class NovelCharacterCreateFormReq {

    /** 所属项目 ID */
    @NotNull(message = "projectId 必填")
    @Min(value = 1, message = "projectId 必须大于 0")
    Long projectId;

    /** 角色名 */
    @NotBlank(message = "角色名不能为空")
    @Size(max = 64)
    String name;

    /** 昵称 / 别名 */
    @Size(max = 128)
    String nickname;

    /** 角色类型（1=主角 2=配角 3=反派 4=工具人） */
    @NotNull(message = "characterType 必填")
    @Min(value = 1, message = "characterType 必须在 1-4 之间")
    @Max(value = 4, message = "characterType 必须在 1-4 之间")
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

    /**
     * P4 4 层人设结构（可选；为空时跳过 4 层校验）。
     * <p>完整填写时由 {@link com.zzdzz.business.novel.common.CharacterProfileValidator} 硬校验
     * （写作禁令 5-6 条 + 演化时间表联动 + 模板级别与字段对齐）。
     */
    CharacterProfile profile;
}