package com.zzdzz.business.novel.persistence.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.zzdzz.common.persistence.entity.BaseAuditEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 素材关联表 DO（小说"接力式"生成链路 · P0 业务侧）。
 *
 * <p>详见 init-202-material-relation-tables.sql。
 *
 * <p><b>核心作用</b>：把"素材库"与"生成结果"（大纲/细纲/章节）解耦，让素材沿生成链路
 * 自然继承，避免用户每次生成都要重新选择素材。
 *
 * <p><b>目标实体枚举（{@link #targetType}）</b>：
 * <ul>
 *   <li>{@code OUTLINE} - 大纲（{@link NovelOutlineDO}）</li>
 *   <li>{@code CHAPTER_OUTLINE} - 细纲（{@link NovelChapterOutlineDO}）</li>
 *   <li>{@code CHAPTER} - 章节正文（{@link NovelChapterDO}）</li>
 *   <li>{@code VOLUME} - 卷（P2 预留）</li>
 * </ul>
 *
 * <p><b>语义角色（{@link #role}）</b>：
 * <ul>
 *   <li>{@code REFERENCE} - 参考（默认）</li>
 *   <li>{@code FORESHADOW} - 伏笔</li>
 *   <li>{@code INSPIRATION} - 灵感</li>
 * </ul>
 *
 * <p><b>挂载来源（{@link #sourceType}）</b>：
 * <ul>
 *   <li>{@code GENERATED} - AI 自动挂载（生成完成时 {@link com.zzdzz.business.novel.service.MaterialRelationService#attachAllByProject} 触发）</li>
 *   <li>{@code MANUAL} - 用户手动挂载（Controller API）</li>
 * </ul>
 *
 * <p><b>继承链查询</b>（SPI L4 素材上下文）：
 * <pre>{@code
 * ChapterGenContextLoader.loadMaterialsForChapter(chapterId) →
 *   1. 直接挂载：target_type=CHAPTER, target_id=chapter.id
 *   2. 细纲继承：target_type=CHAPTER_OUTLINE, target_id=chapter.chapterOutlineId
 *   3. 大纲继承：target_type=OUTLINE, target_id=chapterOutline.outlineId
 *   → 去重 + 排序 + 渲染注入 prompt ${materials} 变量
 * }</pre>
 *
 * @see com.zzdzz.business.novel.service.MaterialRelationService
 * @see com.zzdzz.business.novel.service.generation.MaterialContextRenderer
 */
@Getter
@Setter
@TableName("material_relation")
public class MaterialRelationDO extends BaseAuditEntity {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 素材 id（关联 material.id） */
    private Long materialId;

    /**
     * 目标实体类型。
     * <ul>
     *   <li>OUTLINE - 大纲</li>
     *   <li>CHAPTER_OUTLINE - 细纲</li>
     *   <li>CHAPTER - 章节正文</li>
     *   <li>VOLUME - 卷（P2 预留）</li>
     * </ul>
     */
    private String targetType;

    /** 目标实体 id */
    private Long targetId;

    /**
     * 语义角色（P2 扩展）。
     * <ul>
     *   <li>REFERENCE - 参考（默认）</li>
     *   <li>FORESHADOW - 伏笔</li>
     *   <li>INSPIRATION - 灵感</li>
     * </ul>
     */
    private String role;

    /**
     * 挂载来源。
     * <ul>
     *   <li>GENERATED - AI 自动挂载（生成完成时触发）</li>
     *   <li>MANUAL - 用户手动挂载</li>
     * </ul>
     */
    private String sourceType;

    /** 同 target 下排序权重（0-255，SPI L4 渲染按 sort_order ASC, create_time ASC 排序） */
    private Short sortOrder;

    @Override
    public Long getId() {
        return id;
    }
}