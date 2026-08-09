package com.zzdzz.business.novel.service.parser;

import com.zzdzz.business.novel.api.dto.ParseJobDetailDTO;
import com.zzdzz.business.novel.api.form.ParseStartForm;

import java.util.List;

/**
 * 小说解析 - 任务主流程门面。
 *
 * <h2>职责</h2>
 * <p>暴露给 Controller 的最小接口集：</p>
 * <ul>
 *   <li>{@link #startJob(ParseStartForm)} - 启动解析（创建 job + 异步执行 4 阶段）</li>
 *   <li>{@link #getJobDetail(long)} - 查询详情（含阶段进度 + 章节列表 + 人物列表）</li>
 *   <li>{@link #pauseJob(long)} / {@link #resumeJob(long)} - 暂停 / 恢复</li>
 *   <li>{@link #cancelJob(long)} - 取消（仅 PENDING / PAUSED 可取消）</li>
 *   <li>{@link #listJobs(Long projectId, int page, int size)} - 列表查询</li>
 * </ul>
 *
 * <h2>异步执行</h2>
 * <p>startJob 返回后立即返回，4 阶段在 {@link com.zzdzz.business.novel.service.parser.internal.NovelParseOrchestrator}
 * 中异步执行；前端通过 SSE 订阅进度。</p>
 *
 * @author novel-generator
 * @since 2026-08-08
 */
public interface NovelParseJobService {

    /**
     * 启动解析任务。
     *
     * @param form 上传文件 + projectId + 可选配置
     * @return 任务 id（前端用此订阅 SSE）
     */
    long startJob(ParseStartForm form);

    /**
     * 查询任务详情。
     *
     * @param jobId 任务 id
     * @return 详情 DTO（含 job / chapters / characters）
     */
    ParseJobDetailDTO getJobDetail(long jobId);

    /**
     * 暂停任务。
     */
    void pauseJob(long jobId);

    /**
     * 恢复任务（从断点继续）。
     */
    void resumeJob(long jobId);

    /**
     * 取消任务。
     */
    void cancelJob(long jobId);

    /**
     * 列表查询。
     *
     * @param projectId 项目 id（可选；null 表示全平台）
     * @param page      页码（从 1 开始）
     * @param size      每页条数
     * @return 任务列表
     */
    List<ParseJobDetailDTO> listJobs(Long projectId, int page, int size);

    /**
     * 软删除任务。
     *
     * <p>用于：(a) 用户主动清除失败 / 已完成任务；(b) 同名文件重新上传前清理已结束的旧记录。
     * 删除后记录 {@code deleted=1}，不再可见；唯一约束 {@code (project_id, file_name, deleted=0)} 释放，
     * 同名文件可重新上传。</p>
     *
     * <p><b>保护：</b>运行中任务（任何非 {@link com.zzdzz.business.novel.service.parser.internal.ParseStage#COMPLETED}
     * / {@code FAILED} 状态）不允许删除，必须先 {@link #cancelJob(long)} 或等待完成。</p>
     */
    void deleteJob(long jobId);
}