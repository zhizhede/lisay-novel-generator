package com.zzdzz.business.novel.service.parser.internal;

/**
 * 章纲生成结果（M2.3）。
 *
 * @param chapterId    章节 id
 * @param outlineText  章纲内容（Markdown 格式，200-400 字）
 * @param materialId   同步到 material 表后的 id
 * @param attempts     实际尝试次数（1-3）
 */
public record ChapterOutlineResult(
        Long chapterId,
        String outlineText,
        Long materialId,
        int attempts
) {
}