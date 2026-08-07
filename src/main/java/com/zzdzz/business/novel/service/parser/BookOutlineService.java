package com.zzdzz.business.novel.service.parser;

import com.zzdzz.business.novel.service.parser.internal.StageExecutionResult;

/**
 * 小说解析 - 全书大纲生成阶段服务接口。
 *
 * <h2>职责</h2>
 * <p>阶段④：聚合所有章纲 + 人物列表 → LLM 生成 3000-5000 字全书大纲
 * （mainPlot / coreConflict / theme / volumes / keyCharacterArcs）。</p>
 *
 * <p>写入 {@code material(type=BOOK_OUTLINE)}，不关联业务表
 * （用户在终态决定怎么用：作为新项目的种子大纲？作为参考？）。</p>
 *
 * @see com.zzdzz.business.novel.service.parser.internal.AbstractParseStageService
 * @author novel-generator
 * @since 2026-08-08
 */
public interface BookOutlineService {

    /**
     * 执行全书大纲生成阶段。
     *
     * @param jobId 解析任务 id
     * @return 执行结果
     */
    StageExecutionResult execute(long jobId);
}