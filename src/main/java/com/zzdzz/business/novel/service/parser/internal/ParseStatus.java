package com.zzdzz.business.novel.service.parser.internal;

/**
 * 小说解析 - 任务总状态枚举。
 *
 * <p>对应 {@code novel_parse_job.status} 字段（DDL init-350 §①）。
 * 与 {@code NovelConstants.STATUS_*} 对齐，便于跨业务复用状态机语义。</p>
 *
 * @author novel-generator
 * @since 2026-08-08
 */
public enum ParseStatus {

    /** 待开始（任务刚创建，未启动） */
    PENDING(0),

    /** 进行中（任一阶段在跑） */
    RUNNING(1),

    /** 已完成（所有阶段成功） */
    DONE(2),

    /** 暂停（用户手动暂停） */
    PAUSED(3),

    /** 失败（任一阶段重试耗尽） */
    FAILED(4),

    /** 已取消（用户主动取消） */
    CANCELED(5);

    private final short code;

    ParseStatus(int code) {
        this.code = (short) code;
    }

    public short code() {
        return code;
    }

    /**
     * 从 short 码反查枚举。
     *
     * @param code 数值（0-5）
     * @return 对应枚举值，未匹配返回 {@link #PENDING}
     */
    public static ParseStatus fromCode(short code) {
        for (ParseStatus s : values()) {
            if (s.code == code) {
                return s;
            }
        }
        return PENDING;
    }
}