package com.zzdzz.business.novel.persistence.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.zzdzz.common.persistence.entity.BaseAuditEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 世界观-地点维度 DO（业务侧 §3 ②.3 · P4 D-3 7 维度子表 2/7）。
 *
 * <p>详见 init-100-novel-tables.sql §②.3 表定义。
 *
 * <p>支持自引用（{@code parentId}）构建地点树（大陆→国家→城市→街区）。
 */
@Getter
@Setter
@TableName("novel_world_location")
public class NovelWorldLocationDO extends BaseAuditEntity {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 所属项目 ID */
    private Long projectId;

    /** 所属世界观总表 ID */
    private Long worldbuildingId;

    /** 地点名（如"玄天大陆""幽冥城""听雨楼"） */
    private String locationName;

    /** 地点类型：城市/大陆/位面/秘境 */
    private String locationType;

    /** 父地点 ID（自引用，构成地点树） */
    private Long parentId;

    /** 地点描述 */
    private String description;

    /** 气候 */
    private String climate;

    /** 人口规模 */
    private String population;

    /** 状态（业务状态机，0=草稿 1=已确认 2=已废弃） */
    private Short status;

    @Override
    public Long getId() {
        return id;
    }
}