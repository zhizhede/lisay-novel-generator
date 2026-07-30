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
 * 工作流节点实例 DO。
 *
 * <p>对应表 {@code workflow_node_instance}（见 init-300-workflow-tables.sql §③）。
 *
 * <p>设计要点：
 * <ul>
 *   <li>每次 instance 创建时按 definition.nodeConfig 同步创建节点实例</li>
 *   <li>{@code status} 状态机：
 *       0=PENDING → 1=RUNNING → 2=AWAITING_REVIEW → 3=APPROVED/4=REJECTED → 6=COMPLETED，异常走 7=FAILED</li>
 *   <li>{@code nodeType} 0=GENERATE（AI 生成） 1=HUMAN（人工填写） 2=REVIEW（人工审批节点内产物）</li>
 * </ul>
 */
@Getter
@Setter
@TableName("workflow_node_instance")
public class WorkflowNodeInstanceDO extends BaseAuditEntity {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 外键→workflow_instance.id */
    private Long instanceId;

    /** 节点 key（definition 中定义） */
    private String nodeKey;

    /** 0=GENERATE 1=HUMAN 2=REVIEW */
    private Short nodeType;

    /** 节点名 */
    private String name;

    /** 执行顺序 */
    private Integer seq;

    /** 0=PENDING 1=RUNNING 2=AWAITING_REVIEW 3=APPROVED 4=REJECTED 5=SKIPPED 6=COMPLETED 7=FAILED */
    private Short status;

    /** 节点输入 JSONB */
    @TableField(typeHandler = JsonbStringTypeHandler.class, updateStrategy = FieldStrategy.ALWAYS)
    private String input;

    /** 节点输出 TEXT（AI 生成纯文本 / 用户填写内容） */
    private String output;

    /** 失败原因 */
    private String errorMessage;

    /** 开始时间 */
    private OffsetDateTime startedAt;

    /** 结束时间 */
    private OffsetDateTime finishedAt;

    @Override
    public Long getId() {
        return id;
    }
}
