package com.zzdzz.business.novel.service.parser.internal.candidate;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Layer 1 在真实文件上的活跑测试（克苏鲁的呼唤 txt）。
 *
 * <p>目的：让 Layer 1 跑在真文件上，把候选清单 System.out 出来，
 * 不依赖任何 LLM / Spring / 数据库。
 *
 * <p>v0.2 fix：使用 UTF-8 显式编码，避免 PowerShell GBK 误读。
 *
 * <p>运行命令：{@code mvn test -Dtest=Layer1KusuluLiveRun}
 */
@DisplayName("Layer 1 真文件活跑测试 - 克苏鲁的呼唤")
class Layer1KusuluLiveRun {

    private static final Path TUSULU = Paths.get(
            "e:/Program/JavaGuide/Codes/novel-generator/novel-generator/docs/txt/克苏鲁的呼唤[lunarora.com].txt");

    @Test
    @DisplayName("Layer 1 在克苏鲁 txt 上的真实输出（UTF-8）")
    void liveRun() throws Exception {
        // 1. 读真实文件（UTF-8 显式）
        assertTrue(Files.exists(TUSULU), "文件不存在: " + TUSULU);
        byte[] bytes = Files.readAllBytes(TUSULU);
        String fullText = new String(bytes, StandardCharsets.UTF_8);
        System.out.println("==== Layer 1 活跑测试 · 克苏鲁的呼唤 ====");
        System.out.println("文件路径: " + TUSULU);
        System.out.println("totalBytes=" + bytes.length + ", totalChars=" + fullText.length());

        // 2. 跑 Layer 1（不调 LLM，纯规则）
        long start = System.nanoTime();
        List<ChapterBoundaryCandidate> candidates =
                ChapterBoundaryCandidateGenerator.INSTANCE.generate(fullText);
        long elapsedMs = (System.nanoTime() - start) / 1_000_000;
        System.out.println("Layer 1 耗时 " + elapsedMs + " ms");

        // 3. 统计
        long valid = candidates.stream().filter(c -> c.getConfidence() > 0).count();
        long excluded = candidates.stream().filter(c -> c.getConfidence() == 0).count();
        System.out.println("候选总数=" + candidates.size()
                + " (有效=" + valid + ", 被 EXCLUDE=" + excluded + ")");

        // 4. 打印每条候选
        System.out.println("=".repeat(80));
        System.out.println("候选清单（UTF-8 直接输出）:");
        for (ChapterBoundaryCandidate c : candidates) {
            String primaryRule = c.getEvidence() == null || c.getEvidence().isEmpty()
                    ? "?" : c.getEvidence().get(0).rule().name();
            System.out.printf("  [%2d] conf=%3d  offset=[%6d, %6d)  rule=%-16s  title=%s%n",
                    c.getChapterIndex(), c.getConfidence(), c.getStartOffset(), c.getEndOffset(),
                    primaryRule, c.getTitle());
        }
        System.out.println("=".repeat(80));

        // 5. 真断言：至少要有 1 条候选（零候选说明 Layer 1 全部挂了）
        assertTrue(candidates.size() > 0, "Layer 1 应至少识别出 1 条候选，实际为 0");
        System.out.println("==== 活跑测试通过，Layer 1 在真实文件上识别出 " + candidates.size() + " 条候选 ====");
    }
}