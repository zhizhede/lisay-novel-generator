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
 * 工作流节点对话消息 DO。
 *
 * <p>对应表 {@code workflow_node_chat_message}（见 init-300-workflow-tables.sql §⑤）。
 *
 * <p>设计要点：
 * <ul>
 *   <li>{@code role} 0=USER 1=ASSISTANT 2=SYSTEM</li>
 *   <li>{@code toolCalls} JSONB：记录 AI 调用了哪些 tool（V1 字段预留）</li>
 *   <li>{@code toolCallId} 关联 ai_audit_log.id（V2 串联 AI 调用）</li>
 * </ul>
 */
@Getter
@Setter
@TableName("workflow_node_chat_message")
public class WorkflowNodeChatMessageDO extends BaseAuditEntity {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 外键→workflow_node_instance.id */
    private Long nodeInstanceId;

    /** 冗余外键 */
    private Long instanceId;

    /** 0=USER 1=ASSISTANT 2=SYSTEM */
    private Short role;

    /** 消息正文 */
    private String content;

    /** AI 调用 tool 的记录 JSONB */
    @TableField(typeHandler = JsonbStringTypeHandler.class, updateStrategy = FieldStrategy.ALWAYS)
    private String toolCalls;

    /** 关联 ai_audit_log.id（V1 暂不填） */
    private String toolCallId;

    @Override
    public Long getId() {
        return id;
    }
}
