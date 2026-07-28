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
 * AI 对话会话 DO（P3 Day 3 client-ui 持久化，2026-07-29）。
 *
 * <p>对应表：{@code ai_chat_session}（见 init-130-ai-chat-tables.sql）。
 *
 * <p>设计要点：
 * <ul>
 *   <li>继承 {@link BaseAuditEntity} 6 字段（含 @Version 乐观锁）</li>
 *   <li>{@code userId + lastMessageAt} 复合索引（侧边栏按最后消息时间排序）</li>
 *   <li>{@code modelCode} 冗余存储（避免 join ai_model_config）</li>
 * </ul>
 */
@Getter
@Setter
@TableName("ai_chat_session")
public class ChatSessionDO extends BaseAuditEntity implements Serializable {

    @TableId(type = IdType.ASSIGN_ID)
    Long id;

    /** 当前用户 ID（多设备同步的隔离键）。 */
    Long userId;

    /** 用户类型 ADMIN/CLIENT/SYSTEM。 */
    String userType;

    /** 会话标题（首条消息前 20 字，可被 LLM 自动生成覆盖）。 */
    String title;

    /** AI 总结（用于上下文压缩 + RAG）。 */
    String summary;

    /** 当前会话使用的模型编码（冗余，避免 join）。 */
    String modelCode;

    /** 消息总数（冗余，避免 count）。 */
    Integer messageCount;

    /** 最后消息时间（侧边栏排序）。 */
    OffsetDateTime lastMessageAt;

    /** 状态 1=进行中 2=已归档 0=已删除。 */
    Short status;

    @Override
    public Long getId() {  // BaseAuditEntity 抽象方法实现
        return id;
    }
}