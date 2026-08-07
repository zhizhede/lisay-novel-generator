package com.zzdzz.business.novel.service.parser.internal;

/**
 * 小说切章 - 内置 12 种章节正则（设计文档 §5.2）。
 *
 * <h2>匹配优先级</h2>
 * <p>声明顺序即匹配优先级（更具体的优先）：</p>
 * <ol>
 *   <li>{@link #CN_BRACKET_NUMBERED} (1) - 【第N章】 / 【第N章 ...】</li>
 *   <li>{@link #CN_VOLUME_CHAPTER}   (1) - 第N卷 第N章</li>
 *   <li>{@link #CN_NUMBERED}         (2) - 第N章（中文/阿拉伯数字，行首）</li>
 *   <li>{@link #CN_NUMBERED_HUI}     (2) - 第N回（行首）</li>
 *   <li>{@link #CN_NUMBERED_JIE}     (2) - 第N节（行首）</li>
 *   <li>{@link #CN_NUMBERED_PADDED}  (3) - 第001章（首位为 0）</li>
 *   <li>{@link #EN_CHAPTER_TITLE}    (4) - CHAPTER N: title</li>
 *   <li>{@link #EN_CHAPTER}          (5) - Chapter N / CHAPTER N</li>
 *   <li>{@link #EN_PART}             (5) - Part N / Section N</li>
 *   <li>{@link #CN_SHORT_TITLE}      (6) - N、标题（短篇集）</li>
 *   <li>{@link #CN_SPECIAL}          (7) - 序章 / 楔子 / 引子</li>
 *   <li>{@link #CN_ENDING}           (7) - 终章 / 尾声 / 后记 / 番外</li>
 * </ol>
 *
 * <h2>关键设计：避免正文误切</h2>
 * <p>CN_NUMBERED 系列的 pattern 严格要求"第"在行首（用 {@code ^} 锚定），
 * 避免正文中"我在第五章"这样的提及被误切。
 * CN_NUMBERED_PADDED 严格要求首位为 0（第001章）才能匹配。</p>
 *
 * <h2>字符集注意</h2>
 * <p>Pattern 中所有中文都是字面量字符（不是 unicode 转义），不存在
 * {@code \u20000} 这类 5 位 hex 截断陷阱。</p>
 *
 * @author novel-generator
 * @since 2026-08-08
 */
public enum ChapterRegex {

    /** 【第N章】 / 【第N章 标题】 */
    CN_BRACKET_NUMBERED("^【第\\s*[0-9零一二三四五六七八九十百千万]+\\s*[章回节卷集部篇][^】]*】$", 1),

    /** 第N卷 第N章 */
    CN_VOLUME_CHAPTER("^第\\s*[0-9零一二三四五六七八九十百千万]+\\s*卷.{0,30}第\\s*[0-9零一二三四五六七八九十百千万]+\\s*[章回节].*$", 1),

    /** 第N章：行首"第"，"章"后可跟空白+标题+行尾 */
    CN_NUMBERED("^第\\s*[0-9零一二三四五六七八九十百千万]+\\s*章.*$", 3),

    /** 第N回：行首"第"，"回"后任意 */
    CN_NUMBERED_HUI("^第\\s*[0-9零一二三四五六七八九十百千万]+\\s*回.*$", 3),

    /** 第N节：行首"第"，"节"后任意 */
    CN_NUMBERED_JIE("^第\\s*[0-9零一二三四五六七八九十百千万]+\\s*节.*$", 3),

    /** 第001章：首位为 0（比 CN_NUMBERED 更具体，优先级更高） */
    CN_NUMBERED_PADDED("^第\\s*0\\d+\\s*[章回节卷].*$", 2),

    /** CHAPTER N: title（行首，<b>必须</b>有冒号 + 标题内容） */
    EN_CHAPTER_TITLE("^CHAPTER\\s+[0-9]+\\s*[:：].+$", 4),

    /** Chapter N / CHAPTER N（行首，大小写不敏感） */
    EN_CHAPTER("(?i)^chapter\\s+[0-9]+.*$", 4),

    /** Part N / Section N（行首） */
    EN_PART("(?i)^(part|section)\\s+[0-9]+.*$", 5),

    /** N、标题（短篇集，行首） */
    CN_SHORT_TITLE("^[0-9]+[、].{0,30}$", 6),

    /** 序章 / 楔子 / 引子 / 前言 / 序言 / 序 */
    CN_SPECIAL("^(序章|楔子|引子|前言|序言|序)\\s*$", 7),

    /** 终章 / 尾声 / 后记 / 番外 / 结语 / 完结 / 终 */
    CN_ENDING("^(终章|尾声|后记|番外|结语|完结|终)\\s*$", 7);

    private final String regex;
    private final int priority;

    ChapterRegex(String regex, int priority) {
        this.regex = regex;
        this.priority = priority;
    }

    public String regex() {
        return regex;
    }

    public int priority() {
        return priority;
    }
}