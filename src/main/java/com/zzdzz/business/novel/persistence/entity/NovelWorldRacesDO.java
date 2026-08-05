package com.zzdzz.business.novel.persistence.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.zzdzz.common.persistence.entity.BaseAuditEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 世界观-种族维度 DO（业务侧 §3 ②.7 · P4 D-3 7 维度子表 6/7）。
 *
 * <p>详见 init-100-novel-tables.sql §②.7 表定义。
 *
 * <p>承载种族设定（人族/妖族/精灵/矮人/异人）。
 * {@code traits} 存种族特征 JSON 字符串（数组，如["长寿","夜视","魔法亲和","矮小"]）。
 */
@Getter
@Setter
@TableName("novel_world_races")
public class NovelWorldRacesDO extends BaseAuditEntity {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 所属项目 ID */
    private Long projectId;

    /** 所属世界观总表 ID */
    private Long worldbuildingId;

    /** 种族名（如"人族""妖族""血族""暗精灵"） */
    private String raceName;

    /** 种族特征 JSON 字符串（数组） */
    private String traits;

    /** 平均寿命（如"500年""与天地同寿"） */
    private String lifespan;

    /** 主要栖息地 */
    private String homeland;

    /** 种族描述 */
    private String description;

    /** 状态（业务状态机，0=草稿 1=已确认 2=已废弃） */
    private Short status;

    @Override
    public Long getId() {
        return id;
    }
}