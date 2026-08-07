package com.zzdzz.business.novel.service.parser.internal;

/**
 * 章节审核指令类型（M2.5）。
 *
 * <p>用户在 30s 倒计时期间（或对话中）可提交的指令类型。</p>
 *
 * <h2>5 类指令</h2>
 * <ul>
 *   <li>{@link #APPROVE} - 审核通过当前章节列表</li>
 *   <li>{@link #MERGE}   - 合并相邻章节（如"合并第 3-5 章为第 3 章，标题：xxx"）</li>
 *   <li>{@link #SPLIT}   - 按句子拆分章节（如"第 5 章从'XX'开始切"）</li>
 *   <li>{@link #RENAME}  - 重命名章节（如"把第 7 章标题改为'第七章 大结局'"）</li>
 *   <li>{@link #DELETE}  - 删除章节（如"删除第 4 章，与第 5 章重复"）</li>
 * </ul>
 *
 * <h2>设计取舍</h2>
 * <p>为什么是结构化指令而不是纯自然语言？</p>
 * <ol>
 *   <li><b>可靠性</b>：结构化指令 100% 可执行，自然语言有歧义（"合并 3、4 章" 到底是合并到哪章？）</li>
 *   <li><b>调试性</b>：指令可记录到 novel_parse_log，便于审计和回放</li>
 *   <li><b>AI 对话框简化</b>：自然语言解析由前端 LLM 调用（或后端简单正则）转结构化指令</li>
 * </ol>
 *
 * @author novel-generator
 * @since 2026-08-08
 */
public enum ChapterInstructionType {

    /** 审核通过 */
    APPROVE,

    /** 合并相邻章节 */
    MERGE,

    /** 按句子拆分 */
    SPLIT,

    /** 重命名 */
    RENAME,

    /** 删除 */
    DELETE;

    /**
     * 字符串 → 枚举（大小写不敏感）。
     */
    public static ChapterInstructionType fromString(String s) {
        if (s == null) return null;
        return ChapterInstructionType.valueOf(s.trim().toUpperCase());
    }
}