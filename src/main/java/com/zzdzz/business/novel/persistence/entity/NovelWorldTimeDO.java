package com.zzdzz.business.novel.persistence.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.zzdzz.common.persistence.entity.BaseAuditEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 世界观-时间维度 DO（业务侧 §3 ②.2 · P4 D-3 7 维度子表 1/7）。
 *
 * <p>详见 init-100-novel-tables.sql §②.2 表定义。
 *
 * <p>承载项目时间线（时代名/起始年/结束年/重大事件）。
 * {@code key_events} 用 String 存 JSONB 序列化内容（与 NovelChapterOutlineDO 约定一致）。
 */
@Getter
@Setter
@TableName("novel_world_time")
public class NovelWorldTimeDO extends BaseAuditEntity {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 所属项目 ID（冗余字段，便于按项目过滤） */
    private Long projectId;

    /** 所属世界观总表 ID */
    private Long worldbuildingId;

    /** 时代名（如"第三纪元""大航海时代"） */
    private String eraName;

    /** 起始年（支持虚构纪年，如"纪元元年"） */
    private String startYear;

    /** 结束年 */
    private String endYear;

    /** 重大事件 JSON 字符串 */
    private String keyEvents;

    /** 时间维度描述 */
    private String description;

    /** 状态（业务状态机，0=草稿 1=已确认 2=已废弃） */
    private Short status;

    @Override
    public Long getId() {
        return id;
    }
}