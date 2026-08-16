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

    @TableId(type = IdType.AUTO)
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

    /**
     * 生成状态机（0-5，与章节/细纲/大纲一致）：
     * <ul>
     *   <li>0=草稿</li>
     *   <li>1=生成中（Skill 在跑，前端显示 spinner）</li>
     *   <li>2=已生成（AI 输出成功，可人工校对）</li>
     *   <li>3=已校对（人工审阅通过，未发布）</li>
     *   <li>4=已发布（最终态，{@code content} 锁定）</li>
     *   <li>5=生成失败（详见 errorMessage，可重生成）</li>
     * </ul>
     */
    private Short status;

    /** 生成失败错误信息（status=5 时填） */
    private String errorMessage;

    /** 使用次数 */
    private Integer useCount;

    /** 最后使用时间 */
    private OffsetDateTime lastUsedTime;

    @Override
    public Long getId() {
        return id;
    }
}