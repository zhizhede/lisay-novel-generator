package com.zzdzz.business.novel.persistence.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.zzdzz.common.persistence.entity.BaseAuditEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 小说解析 - LLM 提取出的人物 DO（init-350）。
 *
 * <p>从全文提取后的人物主表 + 同步到 {@code material} 库的关联。
 * {@code characterAliases} 是别名 JSON 数组；{@code appearances} 是出场章节序号数组；
 * {@code personality} 是性格特征 JSON 对象。
 *
 * <p>{@code materialId} 在人物同步到素材库后回填，便于跨模块查询
 * （"这个人物的素材库里完整设定是什么"）。
 *
 * @see <a href="../../../../../../../../resources/db/init/init-350-novel-parse-tables.sql">init-350 §③</a>
 */
@Getter
@Setter
@TableName("novel_parse_character")
public class NovelParseCharacterDO extends BaseAuditEntity {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 关联解析任务 id */
    private Long jobId;

    /** 关联项目 id（冗余便于查询） */
    private Long projectId;

    /** 人物主名 */
    private String characterName;

    /** 别名 JSON 数组 ["张三", "张公子", ...] */
    private String characterAliases;

    /** 出场章节序号 JSON 数组 [1, 3, 5, ...] */
    private String appearances;

    /** 人物简短描述（1-3 句话） */
    private String description;

    /** 性格特征 JSON 对象（tags / depth） */
    private String personality;

    /** 人物背景故事 */
    private String background;

    /** 重要性：0=路人 1=配角 2=主角 3=核心 */
    private Short importance;

    /** 是否主角（0=否 1=是） */
    private Short isProtagonist;

    /** 提取状态：0=待提取 1=提取中 2=已完成 3=失败 */
    private Short extractionStatus;

    /** 提取失败原因 */
    private String extractionError;

    /** 同步到 material 表后的素材 id */
    private Long materialId;

    @Override
    public Long getId() {
        return id;
    }
}