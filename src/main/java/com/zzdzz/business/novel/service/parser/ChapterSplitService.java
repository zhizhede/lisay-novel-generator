package com.zzdzz.business.novel.service.parser;

/**
 * 小说解析 - 切章阶段服务接口。
 *
 * <h2>职责</h2>
 * <p>阶段①：流式读取 TXT → 内置正则匹配 → 切章 → 写 `novel_parse_chapter` → 发布 REVIEW_WAIT。
 * 不调用 LLM，纯本地正则 + 流式 I/O，秒级完成。</p>
 *
 * <h2>关键设计</h2>
 * <ul>
 *   <li><b>内置 12 种正则</b>：设计文档 §5.2</li>
 *   <li><b>流式读取</b>：BufferedReader(8192 buffer) + 50KB 单章缓冲上限</li>
 *   <li><b>字符集检测</b>：BOM → UTF-8 默认 → 异常回退 GBK</li>
 *   <li><b>异常长章</b>：超过 50KB 强制 flush，避免内存爆炸</li>
 * </ul>
 *
 * @see com.zzdzz.business.novel.service.parser.internal.AbstractParseStageService
 * @author novel-generator
 * @since 2026-08-08
 */
public interface ChapterSplitService {

    /**
     * 执行切章阶段。
     *
     * @param jobId 解析任务 id
     * @return 切章结果（章节总数 / 总字数）
     */
    com.zzdzz.business.novel.service.parser.internal.StageExecutionResult execute(long jobId);
}