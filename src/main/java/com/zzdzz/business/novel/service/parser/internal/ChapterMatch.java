package com.zzdzz.business.novel.service.parser.internal;

/**
 * 章节正则匹配结果。
 *
 * @param regex     命中的正则类型
 * @param chapterNo 章节序号（从 0 开始的解析序号，由调用方维护）
 * @param title     章节标题（截取自匹配行）
 * @param rawLine   原始匹配行
 * @param startPos  匹配在原始行中的起始位置（用于日志）
 * @param endPos    匹配在原始行中的结束位置
 */
public record ChapterMatch(
        ChapterRegex regex,
        int chapterNo,
        String title,
        String rawLine,
        int startPos,
        int endPos
) {
}