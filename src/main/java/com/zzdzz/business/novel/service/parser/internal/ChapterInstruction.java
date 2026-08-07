package com.zzdzz.business.novel.service.parser.internal;

import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * 章节审核指令 record（M2.5）。
 *
 * <h2>字段语义</h2>
 * <pre>
 *   type = APPROVE：
 *     chapterIds（可空，表示全部）
 *
 *   type = MERGE：
 *     chapterIds = [3, 4, 5]   要合并的章节序号（连续）
 *     newTitle = "新标题"
 *     → 保留 chapterId=3 的记录，更新 chapterTitle + 把 chapterContent 拼接
 *     → 删除 chapterId=4, 5 的记录
 *
 *   type = SPLIT：
 *     chapterIds = [3]
 *     splitPoint = "字符串X"   从 X 这里切
 *     newTitle = "新标题"      拆分后下半部分的标题（可空）
 *     → 把 chapter 3 拆成两章
 *
 *   type = RENAME：
 *     chapterIds = [3]
 *     newTitle = "新标题"
 *     → 修改 chapter 3 的 chapterTitle
 *
 *   type = DELETE：
 *     chapterIds = [3, 4]
 *     → 删除这些章节（软删除）
 * </pre>
 *
 * @author novel-generator
 * @since 2026-08-08
 */
@Value
@Builder(toBuilder = true)
public class ChapterInstruction {

    /** 指令类型 */
    ChapterInstructionType type;

    /** 关联的章节 id 列表（语义见 javadoc） */
    List<Long> chapterIds;

    /** 新章节标题（MERGE / SPLIT / RENAME 用） */
    String newTitle;

    /** 拆分位置字符串（SPLIT 用） */
    String splitPoint;

    /** 备注（用户原话 / 操作原因） */
    String remark;
}