package com.zzdzz.business.novel.persistence.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.zzdzz.common.persistence.entity.BaseAuditEntity;
import lombok.Getter;
import lombok.Setter;

import java.time.OffsetDateTime;

/**
 * 素材主表 DO（业务侧素材库 · init-200）。
 *
 * <p>所有类型素材统一存储（CHARACTER / SCENE / PLOT / FORESHADOW / WORLDBUILDING / DIALOGUE / QUOTE / SETTING / ITEM / MAGIC_SCROLL / WEAPON）。
 * 详见 init-200-material-tables.sql §②。
 *
 * <p>{@code payload} 与 {@code keywords} 是 JSONB 字段；Java 侧用 String 存序列化字符串（与项目其他 DO 约定一致）。
 */
@Getter
@Setter
@TableName("material")
public class NovelMaterialDO extends BaseAuditEntity {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 业务 code */
    private String code;

    /** 标题 */
    private String title;

    /** 素材类型（CHARACTER/SCENE/PLOT/...） */
    private String type;

    /** 分类 id */
    private Long categoryId;

    /** 简短描述 */
    private String summary;

    /** 完整内容（Markdown / JSON） */
    private String content;

    /** 类型特有字段 JSON 字符串（按 type 动态 schema） */
    private String payload;

    /** 关键词 JSON 字符串 */
    private String keywords;

    /** 来源类型（NOVEL_PARSE / MANUAL / AI_GENERATE / IMPORT） */
    private String sourceType;

    /** 来源引用 */
    private String sourceRef;

    /** 关联项目 id */
    private Long projectId;

    /** 可见性：0=PRIVATE 1=PROJECT 2=PUBLIC */
    private Short visibility;

    /** 业务状态：0=草稿 1=已审核 2=已归档 */
    private Short status;

    /** 使用次数 */
    private Integer useCount;

    /** 最后使用时间 */
    private OffsetDateTime lastUsedTime;

    @Override
    public Long getId() {
        return id;
    }
}