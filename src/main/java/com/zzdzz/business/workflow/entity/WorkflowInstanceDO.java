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

import java.time.OffsetDateTime;

/**
 * 工作流实例 DO。
 *
 * <p>对应表 {@code workflow_instance}（见 init-300-workflow-tables.sql §②）。
 *
 * <p>设计要点：
 * <ul>
 *   <li>{@code definitionId} + {@code definitionVersion} 形成历史快照</li>
 *   <li>{@code context} JSONB：节点间共享上下文（key-value）</li>
 *   <li>{@code status} 0=RUNNING 1=PAUSED 2=COMPLETED 3=FAILED 4=CANCELED</li>
 * </ul>
 */
@Getter
@Setter
@TableName("workflow_instance")
public class WorkflowInstanceDO extends BaseAuditEntity {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 外键→workflow_definition.id */
    private Long definitionId;

    /** 冗余（便于查询） */
    private String definitionCode;

    /** 冗余：定义版本号（记录首次启动时的版本，防止 def 改版回溯） */
    private String definitionVersion;

    /** 关联业务项目（NULL=独立任务） */
    private Long projectId;

    /** 实例名（用户给定或自动生成） */
    private String name;

    /** 0=RUNNING 1=PAUSED 2=COMPLETED 3=FAILED 4=CANCELED */
    private Short status;

    /** 当前活跃节点 key */
    private String currentNodeKey;

    /** 节点间共享上下文 JSONB */
    @TableField(typeHandler = JsonbStringTypeHandler.class, updateStrategy = FieldStrategy.ALWAYS)
    private String context;

    /** 发起人 userId */
    private Long startedBy;

    /** 实际开始时间 */
    private OffsetDateTime startedAt;

    /** 实际结束时间 */
    private OffsetDateTime finishedAt;

    /** 失败原因 */
    private String errorMessage;

    @Override
    public Long getId() {
        return id;
    }
}
