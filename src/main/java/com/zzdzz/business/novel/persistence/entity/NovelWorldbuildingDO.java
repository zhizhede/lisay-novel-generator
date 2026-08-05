package com.zzdzz.business.novel.persistence.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.zzdzz.common.persistence.entity.BaseAuditEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 世界观总表 DO（业务侧 §3 ② · P4 D-3）。
 *
 * <p>详见 init-100-novel-tables.sql §②.1 表定义。
 *
 * <p>世界观设计采用"1 总表 + 7 维度子表"结构：
 * <ul>
 *   <li>本表：项目级容器，记录 worldview 一句话摘要与版本号</li>
 *   <li>7 维度子表：time / location / rules / organizations / power_system / races / artifacts</li>
 * </ul>
 *
 * <p>状态语义（{@link com.zzdzz.business.novel.common.NovelConstants}）：
 * <ul>
 *   <li>0=草稿（未确认，可编辑）</li>
 *   <li>1=已确认（锁定，AI 生成时优先使用）</li>
 *   <li>2=已废弃（仅供版本回溯）</li>
 * </ul>
 *
 * <p>同一项目可有多个 version_tag（如 v1/v2/v3），通过 {@code uk_novel_worldbuilding_project_version} 保证唯一。
 */
@Getter
@Setter
@TableName("novel_worldbuilding")
public class NovelWorldbuildingDO extends BaseAuditEntity {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 所属项目 ID */
    private Long projectId;

    /** 世界观一句话摘要（用于大纲生成上下文 L3 层） */
    private String summary;

    /** 业务版本号（v1/v2/v3） */
    private String versionTag;

    /**
     * 状态（0=草稿 1=已确认 2=已废弃）
     */
    private Short status;

    @Override
    public Long getId() {
        return id;
    }
}