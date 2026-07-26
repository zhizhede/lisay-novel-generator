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
 * <p>状态语义（{@link com.zzdzz.business.novel.common.NovelConstants}）：
 * <pre>
 *   0=草稿  1=已立项  2=生成中  3=已完成  4=已发布  5=已归档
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
     * 项目状态。
     * <ul>
     *   <li>0=草稿（可编辑，可删除）</li>
     *   <li>1=已立项（开始生成大纲）</li>
     *   <li>2=生成中（有 Skill 在跑）</li>
     *   <li>3=已完成（所有章节已生成）</li>
     *   <li>4=已发布（最终态）</li>
     *   <li>5=已归档</li>
     * </ul>
     */
    private Short status;

    @Override
    public Long getId() {
        return id;
    }
}