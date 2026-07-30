package com.zzdzz.business.workflow.entity;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.zzdzz.common.persistence.entity.BaseAuditEntity;
import com.zzdzz.common.persistence.handler.JsonbStringTypeHandler;
import lombok.Getter;
import lombok.Setter;

/**
 * 工作流定义 DO。
 *
 * <p>对应表 {@code workflow_definition}（见 init-300-workflow-tables.sql §①）。
 *
 * <p>设计要点：
 * <ul>
 *   <li>{@code code} 全局唯一（partial unique WHERE deleted=0，跨 scope）</li>
 *   <li>{@code nodeConfig} JSONB 数组（V1：线性列表；V2：DAG）</li>
 *   <li>{@code status} 0=DRAFT 1=PUBLISHED 2=DEPRECATED</li>
 *   <li>{@code scopeType} 0=GLOBAL 1=PRIVATE（私有定义按 userId 隔离）</li>
 * </ul>
 */
@Getter
@Setter
@TableName("workflow_definition")
public class WorkflowDefinitionDO extends BaseAuditEntity {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 业务 code（novel-outline-workflow / novel-full-generation / ...） */
    private String code;

    /** 定义名 */
    private String name;

    /** 业务版本号（如 1.0.0），注意与 BaseAuditEntity.version 乐观锁字段含义不同 */
    private String defVersion;

    /** 描述 */
    private String description;

    /** 节点配置 JSONB 数组 */
    @TableField(typeHandler = JsonbStringTypeHandler.class, updateStrategy = FieldStrategy.ALWAYS)
    private String nodeConfig;

    /** 0=DRAFT 1=PUBLISHED 2=DEPRECATED */
    private Short status;

    /** 0=GLOBAL 1=PRIVATE */
    private Short scopeType;

    /** PRIVATE 时所有者 userId */
    private Long ownerUserId;

    @Override
    public Long getId() {
        return id;
    }
}
