package com.zzdzz.business.material.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.extension.handlers.JacksonTypeHandler;
import com.zzdzz.common.persistence.entity.BaseAuditEntity;
import lombok.Getter;
import lombok.Setter;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

/**
 * 素材主表 DO。
 *
 * <p>对应表 {@code material}（见 init-200-material-tables.sql §②）。
 *
 * <p>设计要点：
 * <ul>
 *   <li>{@code type} + {@code categoryId} 双重定位（type 快速过滤 + category 树定位）</li>
 *   <li>{@code payload} JSONB 存类型特有字段（如人物有"性格/能力"，场景有"地点/时间"）</li>
 *   <li>{@code keywords} 关键词数组（用于快速检索/标签之外的辅助搜索）</li>
 *   <li>{@code visibility} 0=PRIVATE 1=PROJECT 2=PUBLIC</li>
 *   <li>{@code sourceType/sourceRef} 来源追溯（来自哪个项目/章节/解析任务）</li>
 *   <li>{@code useCount} 引用计数（用于"热门素材"排序）</li>
 * </ul>
 */
@Getter
@Setter
@TableName(value = "material", autoResultMap = true)
public class MaterialDO extends BaseAuditEntity {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 业务 code（按 visibility+projectId+type+code 唯一） */
    private String code;

    /** 标题 */
    private String title;

    /** 类型：CHARACTER/SCENE/PLOT/FORESHADOW/WORLDBUILDING/DIALOGUE/QUOTE/SETTING/... */
    private String type;

    /** 分类 id（关联 material_category.id） */
    private Long categoryId;

    /** 简短描述 */
    private String summary;

    /** 完整内容（Markdown / JSON 等） */
    private String content;

    /** 类型特有字段（按 type 动态 schema，JSONB） */
    @TableField(value = "payload", typeHandler = JacksonTypeHandler.class)
    private Map<String, Object> payload;

    /** 关键词数组（JSONB） */
    @TableField(value = "keywords", typeHandler = JacksonTypeHandler.class)
    private List<String> keywords;

    /** 来源类型：NOVEL_PARSE / MANUAL / AI_GENERATE / IMPORT */
    private String sourceType;

    /** 来源引用（projectId/chapterId/parseTaskId） */
    private String sourceRef;

    /** 关联项目（可空） */
    private Long projectId;

    /** 0=PRIVATE 1=PROJECT 2=PUBLIC */
    private Short visibility;

    /** 0=草稿 1=已审核 2=已归档 */
    private Short status;

    /** 引用计数 */
    private Integer useCount;

    /** 最后使用时间 */
    private OffsetDateTime lastUsedTime;

    @Override
    public Long getId() {
        return id;
    }
}
