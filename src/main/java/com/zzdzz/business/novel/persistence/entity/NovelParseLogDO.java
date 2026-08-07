package com.zzdzz.business.novel.persistence.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.zzdzz.common.persistence.entity.BaseAuditEntity;
import lombok.Getter;
import lombok.Setter;

import java.time.OffsetDateTime;

/**
 * 小说解析 - 事件流日志 DO（init-350）。
 *
 * <p>用途有三：
 * <ol>
 *   <li>SSE 事件持久化（前端断线后可按 sequenceNo 重放）</li>
 *   <li>AI 对话框的指令历史（用户"合并第 3、4 章"等动作作为 REVIEW_ACTION 事件记录）</li>
 *   <li>解析过程的审计日志（谁在什么时候上传了什么文件 / 触发了什么操作）</li>
 * </ol>
 *
 * <p>{@code sequenceNo} 单调递增，是断线重放时"补发哪些事件"的依据：
 * 前端连接时传 lastSequenceNo，服务端返回该序号之后的所有事件。
 *
 * <p>{@code occurredAt} 是事件实际发生时间（区别于 {@code createTime} 的入库时间），
 * 用于"30s 倒计时"等需要精准计时的场景。
 *
 * @see <a href="../../../../../../../../resources/db/init/init-350-novel-parse-tables.sql">init-350 §④</a>
 */
@Getter
@Setter
@TableName("novel_parse_log")
public class NovelParseLogDO extends BaseAuditEntity {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 关联解析任务 id */
    private Long jobId;

    /**
     * 事件类型：STAGE_START / STAGE_PROGRESS / CHAPTER_DONE / REVIEW_WAIT /
     * REVIEW_ACTION / ERROR / DONE
     */
    private String eventType;

    /** 关联章节 id（章节级事件；阶段级事件可空） */
    private Long chapterId;

    /** 事件数据 JSONB */
    private String payload;

    /** 事件序号（单调递增，断线重放） */
    private Long sequenceNo;

    /** 事件实际发生时间 */
    private OffsetDateTime occurredAt;

    @Override
    public Long getId() {
        return id;
    }
}