package com.zzdzz.business.novel.persistence.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.zzdzz.common.persistence.entity.BaseAuditEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 小说项目 DO（业务侧 §3 ①）。
 *
 * <p>详见 init-100-novel-tables.sql §① 表定义。
 *
 * <p>状态语义（{@link com.zzdzz.business.novel.common.NovelConstants}，与设计文档 §3.5.10.2 对齐）：
 * <pre>
 *   0=草稿       1=生成中       2=已生成
 *   3=已校对     4=已发布       5=生成失败
 * </pre>
 *
 * <p>字段 {@code code} 是 URL slug（业务唯一，全小写英文字母 + 数字 + 短横线）。
 */
@Getter
@Setter
@TableName("novel_project")
public class NovelProjectDO extends BaseAuditEntity {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 项目代码（业务唯一，URL slug） */
    private String code;

    /** 项目标题 */
    private String title;

    /** 题材（玄幻/都市/科幻/历史/...） */
    private String genre;

    /** 风格指南 ID（关联 ai_skill_definition.id，style guide 类 Skill） */
    private Long styleGuideId;

    /** 目标总章节数 */
    private Integer targetChapterCount;

    /** 目标总字数 */
    private Integer targetWordCount;

    /** 项目描述（剧情简介 / 灵感来源） */
    private String description;

    /**
     * 项目状态（详见 {@link com.zzdzz.business.novel.common.NovelConstants}）：
     * <ul>
     *   <li>0=草稿（可编辑，可删除）</li>
     *   <li>1=生成中（有 Skill 在跑）</li>
     *   <li>2=已生成（AI 输出成功，可人工校对）</li>
     *   <li>3=已校对（人工审阅通过，未发布）</li>
     *   <li>4=已发布（终态，不可直接编辑）</li>
     *   <li>5=生成失败（保留 errorMessage，可重试）</li>
     * </ul>
     */
    private Short status;

    @Override
    public Long getId() {
        return id;
    }
}