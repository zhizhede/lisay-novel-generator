package com.zzdzz.business.novel.persistence.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.zzdzz.common.persistence.entity.BaseAuditEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 角色关系 DO（业务侧 §3 ③.2 · P4 D-4 群像关系总表）。
 *
 * <p>详见 init-100-novel-tables.sql §③.2 表定义 + migrate-50-novel-character-relationship-extension.sql。
 *
 * <p><b>D-4 群像关系 schema 扩展</b>：5 个新字段：
 * <ul>
 *   <li>{@code relationSubtype}：STANDARD / MIRROR / COGNITIVE_BIAS 关系子类型</li>
 *   <li>{@code mirrorAxis}：镜像轴描述（什么基础上分叉，MIRROR 子类型必填）</li>
 *   <li>{@code divergencePoint}：分叉点（哪次选择不同）</li>
 *   <li>{@code privateView}：source 眼中 target 的真实看法（认知偏差）</li>
 *   <li>{@code publicView}：source 对外的标准态度</li>
 * </ul>
 *
 * <p>关系是双向的：A→B 与 B→A 各存一行（{@code privateView} 体现视角差异）。
 */
@Getter
@Setter
@TableName("novel_character_relationship")
public class NovelCharacterRelationshipDO extends BaseAuditEntity {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 所属项目 ID */
    private Long projectId;

    /** 关系发起方角色 ID */
    private Long sourceCharacterId;

    /** 关系接收方角色 ID */
    private Long targetCharacterId;

    /** 关系类型：朋友/敌人/师徒/亲属/恋人/对手/同事/同门/陌生 */
    private String relationType;

    /**
     * 关系强度（0-10）。
     * <p>0=陌生 5=普通 10=生死之交/宿敌
     */
    private Integer relationStrength;

    /** 关系描述 */
    private String description;

    /**
     * 关系子类型（migrate-50 新增）。
     * <p>STANDARD=常规 / MIRROR=镜像（基础相似选择不同） / COGNITIVE_BIAS=认知偏差
     */
    private String relationSubtype;

    /** 镜像轴描述（migrate-50 新增，MIRROR 子类型必填） */
    private String mirrorAxis;

    /** 分叉点（migrate-50 新增） */
    private String divergencePoint;

    /** source 眼中 target 的真实看法（migrate-50 新增） */
    private String privateView;

    /** source 对外的标准态度（migrate-50 新增） */
    private String publicView;

    /** 状态（业务状态机，0=草稿 1=已确认 2=已废弃） */
    private Short status;

    @Override
    public Long getId() {
        return id;
    }
}