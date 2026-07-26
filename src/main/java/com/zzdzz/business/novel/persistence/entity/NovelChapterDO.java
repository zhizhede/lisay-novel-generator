package com.zzdzz.business.novel.persistence.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.zzdzz.common.persistence.entity.BaseAuditEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 章节正文 DO（业务侧 §3 ⑥）。
 *
 * <p>详见 init-100-novel-tables.sql §⑥.1 表定义。
 *
 * <p><b>多版本管理</b>：{@link #currentVersionId} 指向 {@code novel_chapter_version.id}，
 * {@link #content} 是当前生效版本的快照内容（冗余存储便于快速读取，避免 JOIN）。
 * 历史版本在 {@code novel_chapter_version} 表里。
 *
 * <p><b>一致性约束</b>：
 * <ul>
 *   <li>{@code content} 和 {@code current_version_id} 必须同步更新</li>
 *   <li>{@code status=4（已发布）} 后不可直接修改，需走版本管理</li>
 *   <li>{@code status=1（生成中）} 期间可写但不可读</li>
 * </ul>
 */
@Getter
@Setter
@TableName("novel_chapter")
public class NovelChapterDO extends BaseAuditEntity {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 所属项目 ID */
    private Long projectId;

    /** 所属卷 ID（可空） */
    private Long volumeId;

    /** 对应的细纲 ID（细纲 → 章节 1:N） */
    private Long chapterOutlineId;

    /** 章节号（项目内全局唯一） */
    private Integer chapterNo;

    /** 章节标题 */
    private String title;

    /**
     * 当前生效正文。
     * <p>冗余 {@code current_version_id} 的快照内容，便于快速读取，避免 JOIN。
     */
    private String content;

    /** 字数 */
    private Integer wordCount;

    /** 当前生效版本快照 ID */
    private Long currentVersionId;

    /** 当前生效版本号（如 v1/v2/v3） */
    private String currentVersionTag;

    /**
     * 章节状态（业务状态机，0-5）：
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

    @Override
    public Long getId() {
        return id;
    }
}