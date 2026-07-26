package com.zzdzz.business.novel.persistence.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.zzdzz.common.persistence.entity.BaseAuditEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 章节版本快照 DO（业务侧 §7.2 多版本管理）。
 *
 * <p>详见 init-100-novel-tables.sql §⑥.2 表定义。
 *
 * <p><b>两类版本</b>：
 * <ul>
 *   <li>{@code is_user_edited=0}：AI 生成版本（含 model_code + generation_params）</li>
 *   <li>{@code is_user_edited=1}：用户编辑版本（含 user_feedback）</li>
 * </ul>
 *
 * <p><b>回滚流程</b>：选定历史版本 → 将其 content 写入 novel_chapter.content
 * + current_version_id + current_version_tag → 创建新的版本快照（status=1 已应用）。
 *
 * <p><b>性能优化</b>：JSONB 字段（generation_params）用 {@link String} 存，避免 V1 引入 TypeHandler。
 */
@Getter
@Setter
@TableName("novel_chapter_version")
public class NovelChapterVersionDO extends BaseAuditEntity {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 所属章节 ID */
    private Long chapterId;

    /** 所属项目 ID（冗余，便于按项目查询） */
    private Long projectId;

    /** 版本号（v1/v2/v3） */
    private String versionTag;

    /** 快照内容（完整章节正文） */
    private String content;

    /** 字数 */
    private Integer wordCount;

    /**
     * 是否用户编辑（0=AI 生成 1=用户编辑）。
     * <p>业务侧 §7.2 要求两类版本分离，便于回滚时区分。
     */
    private Short isUserEdited;

    /** 生成时使用的模型 code（如 'MiniMax-Text-01'） */
    private String modelCode;

    /** 生成参数 JSON 字符串（temperature/tokens/max_loop） */
    private String generationParams;

    /** 用户反馈（用于驱动重生成） */
    private String userFeedback;

    /**
     * 快照状态。
     * <ul>
     *   <li>0=快照（仅存档）</li>
     *   <li>1=已应用（当前生效）</li>
     *   <li>2=已废弃（被新版本取代）</li>
     * </ul>
     */
    private Short status;

    @Override
    public Long getId() {
        return id;
    }
}