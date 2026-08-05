package com.zzdzz.business.novel.persistence.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.zzdzz.common.persistence.entity.BaseAuditEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 角色 DO（业务侧 §3 ③）。
 *
 * <p>详见 init-100-novel-tables.sql §③.1 表定义。
 *
 * <p>角色类型（{@code character_type}）：
 * <ul>
 *   <li>1=主角（POV 角色）</li>
 *   <li>2=配角（重要配角，推动剧情）</li>
 *   <li>3=反派（对抗主角）</li>
 *   <li>4=工具人（场景 NPC，戏份少）</li>
 * </ul>
 *
 * <p><b>一致性检查</b>：{@link #isAlive} + {@link #deathChapterId} 是 V2 一致性引擎检查
 * "已死角色不能出场" 的核心字段。
 */
@Getter
@Setter
@TableName("novel_character")
public class NovelCharacterDO extends BaseAuditEntity {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 所属项目 ID */
    private Long projectId;

    /** 角色名 */
    private String name;

    /** 昵称 / 别名（多个别名用英文逗号分隔） */
    private String nickname;

    /**
     * 角色类型（1=主角 2=配角 3=反派 4=工具人）
     */
    private Short characterType;

    /** 外貌描述 */
    private String appearance;

    /** 性格描述 */
    private String personality;

    /** 说话方式 / 口头禅 */
    private String speechStyle;

    /** 背景故事 */
    private String background;

    /** 角色动机 */
    private String motivation;

    /** 成长弧线摘要 */
    private String arcSummary;

    /**
     * P4 4 层人设结构化 JSON 字符串（详见 migrate-51-novel-character-profile-jsonb.sql
     * 与 docs/plans/p4-character-template-design.md §1.1）。
     * <p>DB 字段类型：JSONB
     * <p>Java 侧存序列化字符串，Service 层用 Jackson 序列化/反序列化 {@link com.zzdzz.business.novel.api.dto.CharacterProfile}
     */
    private String characterProfile;

    /**
     * 是否存活（0=已死 1=存活）。
     * <p>一致性引擎 V2 会基于此字段 + death_chapter_id 做"已死不能出场"检查。
     */
    private Short isAlive;

    /** 死亡章节 ID（如有） */
    private Long deathChapterId;

    /**
     * 角色卡状态（业务状态机，独立于 NovelProjectDO 的项目状态机）。
     * <ul>
     *   <li>0=草稿（角色设定未填写完整）</li>
     *   <li>1=激活（角色已建立，可用于大纲/细纲生成）</li>
     *   <li>2=生成中（Skill 在跑）</li>
     *   <li>3=已校对（人工审阅通过）</li>
     *   <li>5=生成失败（保留 errorMessage，可重试）</li>
     * </ul>
     *
     * <p>说明：业务实体状态机可独立定义（DEV-STANDARDS §1.2）。
     * 角色没有"已发布"概念（角色作为内容载体，不直接发布），
     * 故状态机值域与 NovelProjectDO 不同。
     */
    private Short status;

    @Override
    public Long getId() {
        return id;
    }
}