package com.zzdzz.business.novel.parser.testdata;

import lombok.extern.slf4j.Slf4j;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * 小说解析测试书生成器（M2.9 集成测试）。
 *
 * <h2>3 本测试书</h2>
 * <ul>
 *   <li>短篇 10 万字（{@code testdata/short.txt}）</li>
 *   <li>中篇 100 万字（{@code testdata/medium.txt}）</li>
 *   <li>长篇 200 万字（{@code testdata/long.txt}）</li>
 * </ul>
 *
 * <h2>特殊用例（5 个）</h2>
 * <ul>
 *   <li>{@code testdata/super-long-chapter.txt} - 1 章 100KB（测试强制 flush）</li>
 *   <li>{@code testdata/no-chapter-marker.txt} - 纯对话无章节标记</li>
 *   <li>{@code testdata/gbk-encoded.txt} - GBK 编码</li>
 *   <li>{@code testdata/bom-utf8.txt} - UTF-8 + BOM</li>
 *   <li>{@code testdata/mixed-crlf.txt} - CRLF 换行</li>
 * </ul>
 *
 * <h2>内容生成策略</h2>
 * <p>用固定模板填充章节（避免外部依赖），保证章节识别 + 大文本处理都覆盖。</p>
 *
 * <h2>如何运行</h2>
 * <pre>
 *   mvn test -Dtest=TestBookGenerator#generateAll -DfailIfNoTests=false
 *   # 或：
 *   java -cp target/test-classes:... com.zzdzz.business.novel.parser.testdata.TestBookGenerator
 * </pre>
 *
 * @author novel-generator
 * @since 2026-08-08
 */
@Slf4j
public final class TestBookGenerator {

    /** 测试书输出目录（src/test/resources/testdata/） */
    public static final Path TESTDATA_DIR = Paths.get("src/test/resources/testdata");

    /** 章节正文模板（不含章节标题，14 个 %s） */
    public static final String CONTENT_TEMPLATE =
            "张三丰在%s修炼%s的神功，经过%s的努力，终于%s。%n"
            + "李寻欢在一旁观看%s，突然%s。%n"
            + "两人%s之后，决定%s，便%s赶%s。%n"
            + "在%s的%s中，张三丰%s，李寻欢%s。%n"
            + "%n";

    private TestBookGenerator() {
    }

    /**
     * 生成所有测试书 + 特殊用例（junit @Test 包装）。
     */
    @Test
    void generateAllOnDemand() throws IOException {
        generateAll();
    }

    /**
     * 生成所有测试书 + 特殊用例。
     */
    public static void generateAll() throws IOException {
        Files.createDirectories(TESTDATA_DIR);
        log.info("[TestBook] 开始生成测试书 → {}", TESTDATA_DIR.toAbsolutePath());

        // 3 本主测试书（按设计要求）
        generateShortBook();
        generateMediumBook();
        generateLongBook();

        // 5 个特殊用例
        generateSuperLongChapter();
        generateNoChapterMarker();
        generateGbkEncoded();
        generateBomUtf8();
        generateMixedCrlf();

        log.info("[TestBook] 全部测试书生成完成");
    }

    /**
     * 短篇 10 万字（500 章节，每章约 200 字）。
     */
    public static void generateShortBook() throws IOException {
        Path target = TESTDATA_DIR.resolve("short.txt");
        try (Writer w = new OutputStreamWriter(Files.newOutputStream(target), StandardCharsets.UTF_8)) {
            for (int i = 1; i <= 500; i++) {
                writeChapter(w, i, "凡人小故事");
            }
        }
        log.info("[TestBook] 短篇 10万字 → short.txt ({} B)", Files.size(target));
    }

    /**
     * 中篇 100 万字（1000 章节，每章约 1000 字）。
     */
    public static void generateMediumBook() throws IOException {
        Path target = TESTDATA_DIR.resolve("medium.txt");
        try (Writer w = new OutputStreamWriter(Files.newOutputStream(target), StandardCharsets.UTF_8)) {
            for (int i = 1; i <= 1000; i++) {
                w.write(String.format("第%d章 凡人修仙途中%n%n", i));
                for (int j = 0; j < 5; j++) {
                    w.write(formatContent(j));
                }
                w.write("\n");
            }
        }
        log.info("[TestBook] 中篇 100万字 → medium.txt ({} B)", Files.size(target));
    }

    /**
     * 长篇 200 万字（1500 章节，每章约 1300 字）。
     */
    public static void generateLongBook() throws IOException {
        Path target = TESTDATA_DIR.resolve("long.txt");
        try (Writer w = new OutputStreamWriter(Files.newOutputStream(target), StandardCharsets.UTF_8)) {
            for (int i = 1; i <= 1500; i++) {
                w.write(String.format("第%d章 凡人修仙之路%n%n", i));
                for (int j = 0; j < 7; j++) {
                    w.write(formatContent(j));
                }
                w.write("\n");
            }
        }
        log.info("[TestBook] 长篇 200万字 → long.txt ({} B)", Files.size(target));
    }

    /**
     * 特殊用例 1：1 章 100KB（测试 MAX_CHAPTER_BUFFER_BYTES 强制 flush）。
     */
    public static void generateSuperLongChapter() throws IOException {
        Path target = TESTDATA_DIR.resolve("super-long-chapter.txt");
        String padding = "张三丰在武当山学艺十六年，终于练成绝世神功，准备下山闯荡江湖。"
                + "李寻欢在一旁观看，突然两人相视一笑，便决定一同赶路前往峨眉山。"
                + "在漫长的旅途中，张三丰勤奋修炼，李寻欢悉心指点，二人配合越发默契。"
                + "\n";
        try (Writer w = new OutputStreamWriter(Files.newOutputStream(target), StandardCharsets.UTF_8)) {
            w.write("【第一章 超长章】\n");
            // 重复 padding 直到 100KB
            while (Files.size(target) < 100 * 1024 || Files.size(target) == 0) {
                w.write(padding);
                w.flush();
            }
            w.write("\n【第二章 新章】\n第二章内容");
        }
        log.info("[TestBook] 超长单章 → super-long-chapter.txt ({} B)", Files.size(target));
    }

    /**
     * 特殊用例 2：纯对话无章节标记。
     */
    public static void generateNoChapterMarker() throws IOException {
        Path target = TESTDATA_DIR.resolve("no-chapter-marker.txt");
        try (Writer w = new OutputStreamWriter(Files.newOutputStream(target), StandardCharsets.UTF_8)) {
            w.write("张三丰在武当山修炼剑法，每天起早摸黑，寒暑不辍。\n\n");
            w.write("李寻欢在江湖上漂泊多年，早已看透世事沧桑。\n\n");
            w.write("两人在酒楼相遇，畅饮三百杯，谈后相相见恨晚。\n\n");
            w.write("他们决定结伴同行，去寻找传说中的九阳真经。\n");
        }
        log.info("[TestBook] 无章节标记 → no-chapter-marker.txt ({} B)", Files.size(target));
    }

    /**
     * 特殊用例 3：GBK 编码（测试字符集自动探测）。
     */
    public static void generateGbkEncoded() throws IOException {
        Path target = TESTDATA_DIR.resolve("gbk-encoded.txt");
        try (Writer w = new OutputStreamWriter(Files.newOutputStream(target),
                java.nio.charset.Charset.forName("GBK"))) {
            for (int i = 1; i <= 5; i++) {
                w.write(String.format("第%d章 GBK编码测试章节%n%n", i));
                w.write(formatContent(0));
                w.write("\n");
            }
        }
        log.info("[TestBook] GBK 编码 → gbk-encoded.txt ({} B)", Files.size(target));
    }

    /**
     * 特殊用例 4：UTF-8 + BOM（测试 BOM 跳过逻辑）。
     */
    public static void generateBomUtf8() throws IOException {
        Path target = TESTDATA_DIR.resolve("bom-utf8.txt");
        // UTF-8 BOM = EF BB BF
        byte[] bom = {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF};
        try (java.io.OutputStream os = Files.newOutputStream(target)) {
            os.write(bom);
            try (Writer w = new OutputStreamWriter(os, StandardCharsets.UTF_8)) {
                for (int i = 1; i <= 3; i++) {
                    w.write(String.format("第%d章 UTF-8 BOM测试章节%n%n", i));
                    w.write(formatContent(0));
                    w.write("\n");
                }
            }
        }
        log.info("[TestBook] BOM UTF-8 → bom-utf8.txt ({} B)", Files.size(target));
    }

    /**
     * 特殊用例 5：CRLF 换行（Windows 风格）。
     */
    public static void generateMixedCrlf() throws IOException {
        Path target = TESTDATA_DIR.resolve("mixed-crlf.txt");
        try (Writer w = new OutputStreamWriter(Files.newOutputStream(target), StandardCharsets.UTF_8)) {
            for (int i = 1; i <= 10; i++) {
                w.write(String.format("第%d章 CRLF换行测试章节\r\n\r\n", i));
                w.write(formatContent(0).replace("\n", "\r\n"));
                w.write("\r\n");
            }
        }
        log.info("[TestBook] CRLF 换行 → mixed-crlf.txt ({} B)", Files.size(target));
    }

    /**
     * 写入一个章节。
     */
    private static void writeChapter(Writer w, int index, String title) throws IOException {
        w.write(String.format("第%d章 %s之%d%n%n", index, title, index));
        w.write(formatContent(0));
        w.write("\n");
    }

    /**
     * 格式化一段内容（5 句约 200 字）。
     */
    private static String formatContent(int seed) {
        String[] places = {"武当山", "少林寺", "峨眉山", "华山", "泰山", "嵩山", "恒山", "衡山", "终南山", "昆仑山"};
        String[] adjectives = {"古老", "神秘", "传奇", "宏大", "精深", "玄妙", "深奥", "磅礴", "浩瀚", "精妙"};
        String[] actions = {"修炼", "习武", "打坐", "悟道", "参禅", "练剑", "舞刀", "搏击", "论道", "研习"};
        String[] results = {"突破瓶颈", "登峰造极", "脱胎换骨", "功力精进", "心境圆融"};
        String[] adverbials = {"夜以继日", "废寝忘食", "持之以恒", "滴水穿石", "铁杵成针", "锲而不舍"};
        String[] emotions = {"欣喜若狂", "感慨万千", "会心一笑", "若有所思", "心驰神往", "心旷神怡"};
        String[] envs = {"雨夜", "风雪", "黎明", "黄昏", "月圆", "星稀", "云开", "日出", "月落", "晨曦"};
        String[] times = {"深夜", "清晨", "午后", "傍晚", "子时", "午时", "黄昏时", "黎明前"};

        java.util.Random r = new java.util.Random(seed * 7919L);
        return String.format(CONTENT_TEMPLATE,
                places[r.nextInt(places.length)],
                adjectives[r.nextInt(adjectives.length)],
                actions[r.nextInt(actions.length)],
                adverbials[r.nextInt(adverbials.length)],
                results[r.nextInt(results.length)],
                adverbials[r.nextInt(adverbials.length)],
                emotions[r.nextInt(emotions.length)],
                actions[r.nextInt(actions.length)],
                results[r.nextInt(results.length)],
                envs[r.nextInt(envs.length)],
                places[r.nextInt(places.length)],
                emotions[r.nextInt(emotions.length)],
                emotions[r.nextInt(emotions.length)],
                times[r.nextInt(times.length)]
        );
    }
}