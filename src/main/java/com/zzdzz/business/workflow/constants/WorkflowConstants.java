package com.zzdzz.business.workflow.constants;

/**
 * 工作流常量（P3 业务 2026-07-31）。
 *
 * <p>状态码段位与 ResultCode 64xx 配套使用：
 * <ul>
 *   <li>definition status:  0=DRAFT 1=PUBLISHED 2=DEPRECATED</li>
 *   <li>instance status:    0=RUNNING 1=PAUSED 2=COMPLETED 3=FAILED 4=CANCELED</li>
 *   <li>node status:        0=PENDING 1=RUNNING 2=AWAITING_REVIEW 3=APPROVED 4=REJECTED 5=SKIPPED 6=COMPLETED 7=FAILED</li>
 *   <li>node type:          0=GENERATE 1=HUMAN 2=REVIEW</li>
 *   <li>review decision:    0=APPROVED 1=REJECTED 2=REQUEST_CHANGES</li>
 *   <li>chat role:          0=USER 1=ASSISTANT 2=SYSTEM</li>
 * </ul>
 */
public final class WorkflowConstants {

    private WorkflowConstants() {}

    // ---------- Definition status ----------
    public static final short DEF_DRAFT = 0;
    public static final short DEF_PUBLISHED = 1;
    public static final short DEF_DEPRECATED = 2;

    // ---------- Instance status ----------
    public static final short INST_RUNNING = 0;
    public static final short INST_PAUSED = 1;
    public static final short INST_COMPLETED = 2;
    public static final short INST_FAILED = 3;
    public static final short INST_CANCELED = 4;

    // ---------- Node status ----------
    public static final short NODE_PENDING = 0;
    public static final short NODE_RUNNING = 1;
    public static final short NODE_AWAITING_REVIEW = 2;
    public static final short NODE_APPROVED = 3;
    public static final short NODE_REJECTED = 4;
    public static final short NODE_SKIPPED = 5;
    public static final short NODE_COMPLETED = 6;
    public static final short NODE_FAILED = 7;

    // ---------- Node type ----------
    public static final short NODE_TYPE_GENERATE = 0;
    public static final short NODE_TYPE_HUMAN = 1;
    public static final short NODE_TYPE_REVIEW = 2;

    // ---------- Review decision ----------
    public static final short DECISION_APPROVED = 0;
    public static final short DECISION_REJECTED = 1;
    public static final short DECISION_REQUEST_CHANGES = 2;

    // ---------- Chat role ----------
    public static final short ROLE_USER = 0;
    public static final short ROLE_ASSISTANT = 1;
    public static final short ROLE_SYSTEM = 2;

    // ---------- ScopeType ----------
    public static final short SCOPE_GLOBAL = 0;
    public static final short SCOPE_PRIVATE = 1;
}
