package com.zzdzz.business.workflow.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.zzdzz.common.persistence.entity.BaseAuditEntity;
import lombok.Getter;
import lombok.Setter;

import java.time.OffsetDateTime;

/**
 * 工作流节点评审 DO。
 *
 * <p>对应表 {@code workflow_node_review}（见 init-300-workflow-tables.sql §④）。
 *
 * <p>设计要点：
 * <ul>
 *   <li>同 nodeInstance 可有多个评审历史（最新一条为准）</li>
 *   <li>{@code decision} 0=APPROVED 1=REJECTED 2=REQUEST_CHANGES</li>
 *   <li>{@code reviewerId} + {@code reviewerName} 冗余（便于显示 / 防 join）</li>
 * </ul>
 */
@Getter
@Setter
@TableName("workflow_node_review")
public class WorkflowNodeReviewDO extends BaseAuditEntity {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 外键→workflow_node_instance.id */
    private Long nodeInstanceId;

    /** 冗余外键（便于 JOIN 查询） */
    private Long instanceId;

    /** 0=APPROVED 1=REJECTED 2=REQUEST_CHANGES */
    private Short decision;

    /** 评审意见 */
    private String comment;

    /** 评审人 userId */
    private Long reviewerId;

    /** 冗余：评审人 name */
    private String reviewerName;

    /** 评审时间 */
    private OffsetDateTime reviewedAt;

    @Override
    public Long getId() {
        return id;
    }
}
