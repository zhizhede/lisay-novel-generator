package com.zzdzz.ai.persistence.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.zzdzz.common.persistence.entity.BaseAuditEntity;
import lombok.Getter;
import lombok.Setter;

import java.io.Serializable;
import java.time.OffsetDateTime;

/**
 * AI 对话消息 DO（P3 Day 3 client-ui 持久化，2026-07-29）。
 *
 * <p>对应表：{@code ai_chat_message}（见 init-130-ai-chat-tables.sql）。
 *
 * <p>设计要点：
 * <ul>
 *   <li>{@code role}: user / assistant / system / tool（OpenAI 标准）</li>
 *   <li>{@code toolCalls}: role=assistant 时记录 LLM 决策调用的 tool 列表（JSONB）</li>
 *   <li>{@code toolName/toolCallId}: role=tool 时记录被调用的 tool 名称</li>
 *   <li>{@code sessionId + createTime} 复合索引（按时间序读消息）</li>
 * </ul>
 */
@Getter
@Setter
@TableName("ai_chat_message")
public class ChatMessageDO extends BaseAuditEntity implements Serializable {

    @TableId(type = IdType.ASSIGN_ID)
    Long id;

    /** 所属会话 ID。 */
    Long sessionId;

    /** 角色 user / assistant / system / tool。 */
    String role;

    /** 消息内容（assistant 含 Markdown / tool 含 JSON）。 */
    String content;

    /** role=tool 时记录被调用的 tool 名称。 */
    String toolName;

    /** role=tool 时记录 LLM 的 tool_call_id（用于回传结果）。 */
    String toolCallId;

    /** role=assistant 时记录 LLM 决策调用的 tool 列表（JSONB）。 */
    String toolCalls;

    /** 实际使用模型编码。 */
    String usedModel;

    /** 提示 token 数。 */
    Integer promptTokens;

    /** 生成 token 数。 */
    Integer completionTokens;

    /** 总 token 数。 */
    Integer totalTokens;

    /** 调用耗时（毫秒）。 */
    Integer latencyMs;

    /** 完成原因 stop / length / tool_calls。 */
    String finishReason;

    /** 错误码（成功为 0）。 */
    Integer errorCode;

    /** 错误信息。 */
    String errorMessage;

    @Override
    public Long getId() {  // BaseAuditEntity 抽象方法实现
        return id;
    }
}