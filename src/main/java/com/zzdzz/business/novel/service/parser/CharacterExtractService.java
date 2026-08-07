package com.zzdzz.business.novel.service.parser;

import com.zzdzz.business.novel.service.parser.internal.StageExecutionResult;

/**
 * 小说解析 - 人物抽取阶段服务接口。
 *
 * <h2>职责</h2>
 * <p>阶段③（两步式）：</p>
 * <ol>
 *   <li><b>逐章抽取</b>：每章 LLM 输出 {@code [{name, role, firstAppearance}]}</li>
 *   <li><b>跨章聚合</b>：把所有抽取结果一次性给 LLM 做同名合并 + 别名归一</li>
 *   <li><b>写入</b>：{@code material(type=CHARACTER)} + {@code novel_parse_character}</li>
 * </ol>
 *
 * <h2>设计取舍</h2>
 * <p>为什么不一步调 LLM 输出所有人物？200 万字小说的所有人物上下文会超 LLM token 上限。
 * 两步法是工业界通用做法（先抽再聚合）。</p>
 *
 * @see com.zzdzz.business.novel.service.parser.internal.AbstractParseStageService
 * @author novel-generator
 * @since 2026-08-08
 */
public interface CharacterExtractService {

    /**
     * 执行人物抽取阶段。
     *
     * @param jobId 解析任务 id
     * @return 执行结果
     */
    StageExecutionResult execute(long jobId);
}