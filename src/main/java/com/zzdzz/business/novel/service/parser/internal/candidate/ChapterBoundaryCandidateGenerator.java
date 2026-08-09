package com.zzdzz.business.novel.service.parser.internal.candidate;

import com.zzdzz.business.novel.service.parser.internal.ChapterMatch;
import com.zzdzz.business.novel.service.parser.internal.ChapterRegex;
import com.zzdzz.business.novel.service.parser.internal.ChapterRegexRegistry;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 章节边界候选生成器（Layer 1 规则预筛器）。
 *
 * <h2>职责</h2>
 * 给定 fullText，产出排序好的 {@link ChapterBoundaryCandidate} 列表。
 * 这是 Layer 2 LLM 验证的前置步骤，旨在降低 LLM token 用量 + 提供可解释证据链。
 *
 * <h2>复用策略</h2>
 * <p>不重新实现 12 种章节正则，而是复用现有 {@link ChapterRegexRegistry} 做单行匹配。
 * Layer 1 独有的工作只有：
 * <ul>
 *   <li><b>上下文验证</b>：行前后空行 + 后接正文长度</li>
 *   <li><b>TOC 区段检测（v0.2 启发式）</b>：不依赖"目录"关键字，用聚集启发式</li>
 *   <li><b>短篇标题规则 (SHORT_STORY_TITLE)</b>：Registry 不覆盖的独行中文标题</li>
 *   <li><b>短文集加成 (SHORT_STORY_COLLECTION_BOOST)</b>：同类型 ≥3 个 SHORT_STORY_TITLE → 提升置信度</li>
 *   <li><b>冲突熔断</b>：EXCLUDE 与 IDENTIFIER 同 offset → 强制置信度 0</li>
 *   <li><b>重排 + 计算 endOffset</b>：按 startOffset 升序，把下一候选 start 作为本候选 end</li>
 * </ul>
 *
 * <h2>流程（7 阶段）</h2>
 * <pre>
 * A. 行表 + 偏移表
 * B. TOC 区段探测（v0.2 启发式）
 * C. Registry 单行扫描 + SHORT_STORY_TITLE 扫描 → RawHit 列表
 * D. 按 startOffset 去重（合并多规则命中）
 * E. EXCLUDE 应用（IN_TOC_SECTION / SHORT_BODY_AFTER_TITLE） + 冲突熔断
 * F. CONTEXT_BOOST 应用（SHORT_STORY_COLLECTION_BOOST）
 * G. 按 startOffset 排序、chapterIndex 重编号、endOffset 计算
 * </pre>
 *
 * <h2>v0.2 真文件验证</h2>
 * <p>克苏鲁的呼唤 txt 实跑：第一版（依赖"目录"关键字）识别出 0 个候选。
 * v0.2 改用"前 20% 内 SHORT_STORY_TITLE 形态聚集 ≥ 2 条"启发式后，正常识别。</p>
 *
 * @author novel-generator
 * @since 2026-08-09 (Layer 1 v0.1 → v0.2)
 */
public class ChapterBoundaryCandidateGenerator {

    // ===== 阈值常量 =====

    /**
     * EXCLUDE 触发：候选后接正文 < 此值。
     * v0.2 修正：与 SHORT_STORY_MIN_BODY_CHARS 对齐为 500，避免与"标题必须 ≥ 500 正文"判定产生冲突。
     */
    private static final int SHORT_BODY_THRESHOLD_CHARS = 500;

    /** SHORT_STORY_TITLE 触发：候选后接正文 >= 此值 */
    private static final int SHORT_STORY_MIN_BODY_CHARS = 500;

    /** 独行中文短篇标题字符长度上限（含允许空白） */
    private static final int SHORT_STORY_TITLE_MAX_CHARS = 12;

    /** 短文集加成：同类型候选达到此阈值即触发 +15 置信度 */
    private static final int SHORT_STORY_COLLECTION_THRESHOLD = 3;

    /** TOC 区段检测：在文件前 20% 行内找聚集 */
    private static final double TOC_SCAN_FRACTION = 0.20;

    /** TOC 区段检测：相邻命中之间允许的最大间隔（行） */
    private static final int TOC_CLUSTER_MAX_GAP = 3;

    /** TOC 区段检测：聚集命中数 ≥ 此值才视为目录 */
    private static final int TOC_CLUSTER_MIN_COUNT = 2;

    // ===== TOC 关键词集合（跨中英日，作为后备启发） =====

    private static final Set<String> TOC_HEADINGS = Set.of(
            "目  录", "目 录", "目录",
            "目次",
            "CONTENTS", "Contents",
            "INDEX", "Index",
            "TOC", "Table of Contents", "TABLE OF CONTENTS"
    );

    // ===== Pattern 缓存 =====

    /** 独行中文短篇标题：2-12 个汉字，首尾必须是汉字，中间允许空白（普通/全角/EM） */
    private static final Pattern SHORT_STORY_TITLE_LINE = Pattern.compile(
            "^[\\u4e00-\\u9fa5][\\u4e00-\\u9fa5\\s\u3000\u2003]{0,11}[\\u4e00-\\u9fa5]$"
    );

    // ===== 单例 =====

    public static final ChapterBoundaryCandidateGenerator INSTANCE = new ChapterBoundaryCandidateGenerator();

    // ===== 公共入口 =====

    /**
     * 给定全文，返回排序好的候选章节边界列表。
     *
     * @param fullText 全文（含可能的目录段 / 正文 / 脚注）
     * @return 候选列表，按 startOffset 升序；空列表表示无候选
     */
    public List<ChapterBoundaryCandidate> generate(String fullText) {
        if (fullText == null || fullText.isEmpty()) {
            return List.of();
        }

        // 阶段 A：行表 + 偏移表
        List<String> lines = splitLines(fullText);
        int[] lineStartOffsets = computeLineStartOffsets(fullText);
        int totalChars = fullText.length();

        // 阶段 B：TOC 区段探测（v0.2 启发式版）
        TocRange toc = detectTocRange(lines);

        // 阶段 C：扫描 RawHit
        List<RawHit> rawHits = new ArrayList<>();
        rawHits.addAll(scanWithRegistry(lines, lineStartOffsets));
        rawHits.addAll(scanShortStoryTitles(lines, lineStartOffsets, toc));

        // 阶段 D：按 startOffset 去重合并
        Map<Integer, RawHitBucket> buckets = bucketByOffset(rawHits);

        // 阶段 E：EXCLUDE 应用 + 冲突熔断 → 候选列表
        List<ChapterBoundaryCandidate> candidates = new ArrayList<>();
        for (Map.Entry<Integer, RawHitBucket> entry : buckets.entrySet()) {
            candidates.add(
                    buildCandidateWithExclusions(
                            entry.getKey(), entry.getValue(),
                            lines, lineStartOffsets, toc)
            );
        }

        // 阶段 F：CONTEXT_BOOST（短文集加成）
        applyCollectionBoost(candidates);

        // 阶段 G：排序 + 重编号 + 计算 endOffset
        candidates.sort(Comparator.comparingInt(ChapterBoundaryCandidate::getStartOffset));
        List<ChapterBoundaryCandidate> finalList = new ArrayList<>(candidates.size());
        for (int i = 0; i < candidates.size(); i++) {
            ChapterBoundaryCandidate cur = candidates.get(i);
            int endOffset = (i + 1 < candidates.size())
                    ? candidates.get(i + 1).getStartOffset()
                    : totalChars;
            finalList.add(cur.withChapterIndex(i + 1).withEndOffset(endOffset));
        }
        return finalList;
    }

    // ====================================================================
    // 阶段 A：行表 + 偏移表
    // ====================================================================

    /**
     * 按 \r\n / \r / \n 切分，保留空行（用 limit = -1 保证尾部空行不丢）。
     */
    private static List<String> splitLines(String text) {
        String[] parts = text.split("\\r\\n|\\r|\\n", -1);
        List<String> out = new ArrayList<>(parts.length);
        for (String p : parts) {
            out.add(p);
        }
        return out;
    }

    /**
     * 计算每行在原文中的起始字符偏移；lineStartOffsets[i] = lines[i] 在 fullText 中的偏移。
     */
    private static int[] computeLineStartOffsets(String fullText) {
        List<Integer> offsets = new ArrayList<>();
        offsets.add(0);
        int len = fullText.length();
        for (int i = 0; i < len; i++) {
            char c = fullText.charAt(i);
            if (c == '\r') {
                if (i + 1 < len && fullText.charAt(i + 1) == '\n') {
                    i++;
                }
                if (i + 1 < len || (i + 1 == len && fullText.charAt(len - 1) == '\n')) {
                    offsets.add(i + 1);
                }
            } else if (c == '\n') {
                offsets.add(i + 1);
            }
        }
        int[] arr = new int[offsets.size()];
        for (int i = 0; i < arr.length; i++) {
            arr[i] = offsets.get(i);
        }
        return arr;
    }

    // ====================================================================
    // 阶段 B：TOC 区段探测（v0.2 启发式版）
    // ====================================================================

    /**
     * TOC 区段范围。行号 [startInclusive, endExclusive) 即为目录段，行内命中按 EXCLUDE 处理。
     *
     * <p>v0.2 启发式算法（不依赖"目录/CONTENTS"关键字）：
     * <ol>
     *   <li>在前 20% 行内扫所有 SHORT_STORY_TITLE 形态命中行号</li>
     *   <li>找最大聚集区段（连续命中之间间隔 ≤ 3 行）</li>
     *   <li>聚集 ≥ 2 条 → 视为目录</li>
     *   <li>TOC 区段 = 聚集首尾扩展到邻近非空行</li>
     * </ol>
     *
     * <p>后备策略：若启发式未命中，再尝试"目录/CONTENTS"独立行匹配。
     */
    public record TocRange(int startInclusive, int endExclusive) {
        public static final TocRange NOT_FOUND = new TocRange(-1, -1);

        public boolean containsLine(int lineIndex) {
            return lineIndex >= startInclusive && lineIndex < endExclusive;
        }
    }

    /**
     * 探测 TOC 区段。
     *
     * <p>v0.2：先用 SHORT_STORY_TITLE 聚集启发式；失败后用"目录/CONTENTS"关键字后备。
     */
    private TocRange detectTocRange(List<String> lines) {
        TocRange heuristic = detectTocByCluster(lines);
        if (heuristic != TocRange.NOT_FOUND) {
            return heuristic;
        }
        return detectTocByKeyword(lines);
    }

    /**
     * 启发式：前 20% 内 SHORT_STORY_TITLE 形态命中行号聚集 ≥ 2 条 → 视为目录。
     *
     * <p>典型应用：克苏鲁的呼唤 txt 没有"目录"二字，但 line 19~33 有 8 个独立中文标题聚集 → 视为目录。
     */
    private TocRange detectTocByCluster(List<String> lines) {
        int scanLimit = (int) Math.floor(lines.size() * TOC_SCAN_FRACTION);

        // 第一步：收集所有 SHORT_STORY_TITLE 形态命中行号
        List<Integer> titleLineIdx = new ArrayList<>();
        for (int i = 0; i < scanLimit && i < lines.size(); i++) {
            String raw = lines.get(i);
            if (raw == null) continue;
            String trimmed = raw.trim();
            if (trimmed.isEmpty()) continue;
            if (trimmed.length() > SHORT_STORY_TITLE_MAX_CHARS) continue;
            if (!SHORT_STORY_TITLE_LINE.matcher(trimmed).matches()) continue;
            titleLineIdx.add(i);
        }

        if (titleLineIdx.size() < TOC_CLUSTER_MIN_COUNT) {
            return TocRange.NOT_FOUND;
        }

        // 第二步：找最大聚集区段
        int clusterStart = titleLineIdx.get(0);
        int clusterEnd = titleLineIdx.get(0);
        int bestStart = -1, bestEnd = -1, bestCount = 0;
        for (int k = 1; k < titleLineIdx.size(); k++) {
            int prev = titleLineIdx.get(k - 1);
            int cur = titleLineIdx.get(k);
            if (cur - prev <= TOC_CLUSTER_MAX_GAP) {
                clusterEnd = cur;
            } else {
                int c = (clusterEnd - clusterStart + 1); // cluster 内命中行号数 ≈ 命中数
                if (c > bestCount) {
                    bestStart = clusterStart;
                    bestEnd = clusterEnd;
                    bestCount = c;
                }
                clusterStart = cur;
                clusterEnd = cur;
            }
        }
        int tail = (clusterEnd - clusterStart + 1);
        if (tail > bestCount) {
            bestStart = clusterStart;
            bestEnd = clusterEnd;
            bestCount = tail;
        }

        if (bestStart < 0 || bestCount < TOC_CLUSTER_MIN_COUNT) {
            return TocRange.NOT_FOUND;
        }

        // 第三步：扩展到 cluster 上方第一个非空行
        int tocStart = bestStart;
        for (int i = bestStart - 1; i >= 0; i--) {
            String s = lines.get(i);
            if (s == null || s.isBlank()) continue;
            tocStart = i;
            break;
        }
        // 第四步：扩展到 cluster 最后命中之后的空行段（toc 区段停在第一个非空行的前一行）
        // 【v0.2 修复】如果向下扩展到第一个非空行就 break，会把"目录后紧邻的真章节标题"误吞
        // 正确行为：跳过所有连续空行，停在第一个非空行的前一行（即该非空行不属于 toc 区段）
        int tocEnd = bestEnd + 1;
        for (int i = bestEnd + 1; i < lines.size(); i++) {
            String s = lines.get(i);
            if (s == null || s.isBlank()) {
                tocEnd = i + 1;
                continue;
            }
            // 遇到第一个非空行 → tocEnd 停在它前一行（不包含该非空行）
            tocEnd = i;
            break;
        }
        return new TocRange(tocStart, tocEnd);
    }

    /**
     * 后备：扫描"目录/CONTENTS"独立行 + 紧随的目录条目行（前 20% 内）。
     */
    private TocRange detectTocByKeyword(List<String> lines) {
        int scanLimit = (int) Math.floor(lines.size() * TOC_SCAN_FRACTION);
        int tocStartLine = -1;
        for (int i = 0; i < scanLimit; i++) {
            String line = lines.get(i);
            if (line == null) continue;
            String trimmed = line.trim();
            if (TOC_HEADINGS.contains(trimmed)) {
                tocStartLine = i;
                break;
            }
        }
        if (tocStartLine < 0) {
            return TocRange.NOT_FOUND;
        }
        int lastTocLine = tocStartLine;
        int tocScanLimit = Math.min(scanLimit + 30, lines.size());
        for (int i = tocStartLine + 1; i < tocScanLimit; i++) {
            String raw = lines.get(i);
            if (raw == null || raw.isBlank()) continue;
            String trimmed = raw.trim();
            boolean isTocLine =
                    ChapterRegexRegistry.match(raw).isPresent()
                            || (trimmed.length() > 0 && SHORT_STORY_TITLE_LINE.matcher(trimmed).matches());
            if (isTocLine) {
                lastTocLine = i;
            } else {
                break;
            }
        }
        return new TocRange(tocStartLine, lastTocLine + 1);
    }

    // ====================================================================
    // 阶段 C：扫描 RawHit
    // ====================================================================

    /**
     * 用现有 {@link ChapterRegexRegistry} 单行扫描每行，转换为 RawHit。
     */
    private List<RawHit> scanWithRegistry(List<String> lines, int[] lineStartOffsets) {
        List<RawHit> raw = new ArrayList<>();
        int[] holder = {0};
        for (String line : lines) {
            int idx = holder[0]++;
            if (line == null || line.isEmpty()) continue;
            final int captured = idx;
            ChapterRegexRegistry.match(line).ifPresent(m -> raw.add(toRawHit(m, captured, lineStartOffsets[captured])));
        }
        return raw;
    }

    /**
     * Registry 命中 → RawHit 映射。ChapterRegex → CandidateRule 一一对应。
     */
    private RawHit toRawHit(ChapterMatch m, int lineIndex, int startOffset) {
        CandidateRule rule = mapRule(m.regex());
        return new RawHit(rule, m, startOffset, lineIndex);
    }

    /**
     * ChapterRegex → CandidateRule 同义映射（IDENTIFIER 类）。
     */
    private CandidateRule mapRule(ChapterRegex regex) {
        return switch (regex) {
            case CN_BRACKET_NUMBERED -> CandidateRule.CN_BRACKET_NUMBERED;
            case CN_VOLUME_CHAPTER -> CandidateRule.CN_VOLUME_CHAPTER;
            case CN_NUMBERED -> CandidateRule.CN_NUMBERED;
            case CN_NUMBERED_HUI -> CandidateRule.CN_NUMBERED_HUI;
            case CN_NUMBERED_JIE -> CandidateRule.CN_NUMBERED_JIE;
            case CN_NUMBERED_PADDED -> CandidateRule.CN_NUMBERED_PADDED;
            case EN_CHAPTER_TITLE -> CandidateRule.EN_CHAPTER_TITLE;
            case EN_CHAPTER -> CandidateRule.EN_CHAPTER;
            case EN_PART -> CandidateRule.EN_PART;
            case CN_SHORT_TITLE -> CandidateRule.CN_SHORT_TITLE;
            case CN_SPECIAL -> CandidateRule.CN_SPECIAL;
            case CN_ENDING -> CandidateRule.CN_ENDING;
        };
    }

    /**
     * 扫描 SHORT_STORY_TITLE 命中（Registry 不覆盖此形态）：
     * <ul>
     *   <li>行内容是 2-12 个汉字（中间允许普通空格/全角/EM SPACE）</li>
     *   <li>上下空行（边缘允许文本首/尾）</li>
     *   <li>后接正文 >= 500 字符</li>
     *   <li>不在 TOC 区段内</li>
     * </ul>
     */
    private List<RawHit> scanShortStoryTitles(List<String> lines, int[] lineStartOffsets,
                                              TocRange toc) {
        List<RawHit> raw = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            if (toc != null && toc != TocRange.NOT_FOUND && toc.containsLine(i)) continue;

            String line = lines.get(i);
            if (line == null) continue;
            String trimmed = line.trim();
            if (trimmed.isEmpty()) continue;
            if (trimmed.length() > SHORT_STORY_TITLE_MAX_CHARS) continue;
            if (!SHORT_STORY_TITLE_LINE.matcher(trimmed).matches()) continue;

            // 上下空行
            if (i > 0) {
                String prev = lines.get(i - 1);
                if (prev != null && !prev.isBlank()) continue;
            }
            if (i < lines.size() - 1) {
                String next = lines.get(i + 1);
                if (next != null && !next.isBlank()) continue;
            }
            // 后接正文 >= 500 字符
            int body = contentCharsBelow(lines, i);
            if (body < SHORT_STORY_MIN_BODY_CHARS) continue;

            // 构造一个伪 ChapterMatch（不入 Registry，仅供 RawHit 携带）
            ChapterMatch m = new ChapterMatch(
                    null,  // SHORT_STORY_TITLE 不是 ChapterRegex 枚举值
                    0,
                    trimmed,
                    line,
                    0,
                    trimmed.length()
            );
            raw.add(new RawHit(CandidateRule.SHORT_STORY_TITLE, m, lineStartOffsets[i], i));
        }
        return raw;
    }

    /**
     * 统计从 lineIndex+1 开始"标题下方正文"的总字符数（含中间空行/页码等元数据）。
     *
     * <h3>v0.2 修复</h3>
     * <p>v0.1 版本用"下一个空行停止"算法，对"标题 → 空行 → 页码 → 空行 → 长正文"格式
     * （克苏鲁等纯文本电子书常见）误判为正文只有 2 字符。v0.2 改为"10+ 连续空行视为章节
     * 分隔停止"，其它空行/页码等都计入字符数，保证正文章节被正确判定为 ≥ 500 字符。</p>
     *
     * <p>适用：
     * <ul>
     *   <li>短篇集："标题 → 空行 → 几百字符正文"</li>
     *   <li>纯文本电子书："标题 → 5空行 → 页码 → 3空行 → 正文"</li>
     * </ul>
     */
    private static int contentCharsBelow(List<String> lines, int lineIndex) {
        int count = 0;
        int consecutiveBlanks = 0;
        for (int i = lineIndex + 1; i < lines.size(); i++) {
            String s = lines.get(i);
            if (s == null || s.isBlank()) {
                consecutiveBlanks++;
                // 10+ 连续空行才视为章节分隔（避免克苏鲁"标题→5空→页码→3空→正文"误判）
                if (consecutiveBlanks >= 10) break;
                count += 1; // 空行也计入字符（占位）
                continue;
            }
            consecutiveBlanks = 0;
            count += s.length() + 1; // +1 for newline
        }
        return count;
    }

    // ====================================================================
    // 阶段 D：去重合并（同 offset 多 RawHit → 一个 RawHitBucket）
    // ====================================================================

    /**
     * 同 startOffset 上的多条 RawHit 合并为一个 Bucket。
     * Layer 1 v0.1：取第一条 RawHit 作为主体（Registry priority 已排序过）。
     * Phase 2 可改为"取 baseScore 最高的"或"合并 evidence"。
     */
    private record RawHitBucket(RawHit primary, List<RawHit> peers) {
    }

    private Map<Integer, RawHitBucket> bucketByOffset(List<RawHit> rawHits) {
        Map<Integer, RawHitBucket> out = new LinkedHashMap<>();
        for (RawHit r : rawHits) {
            RawHitBucket existing = out.get(r.startOffset());
            if (existing == null) {
                out.put(r.startOffset(), new RawHitBucket(r, new ArrayList<>()));
            } else {
                existing.peers().add(r);
            }
        }
        return out;
    }

    // ====================================================================
    // 阶段 E：EXCLUDE 应用 + 冲突熔断
    // ====================================================================

    /**
     * 由 RawHitBucket 构造候选，并应用 EXCLUDE 规则（如有触发，置信度归零）。
     */
    private ChapterBoundaryCandidate buildCandidateWithExclusions(
            int offset, RawHitBucket bucket,
            List<String> lines, int[] lineStartOffsets, TocRange toc) {

        RawHit primary = bucket.primary();
        int lineIdx = primary.hitLineIndex();
        List<RuleHit> evidence = new ArrayList<>();
        evidence.add(new RuleHit(
                primary.mappedRule(),
                lineIdx,
                primary.match().rawLine(),
                "Registry 命中 / SHORT_STORY_TITLE 命中"
        ));
        // 把 peers 也加进证据（保守：v0.1 仅记录，不调整 confidence）
        for (RawHit peer : bucket.peers()) {
            evidence.add(new RuleHit(
                    peer.mappedRule(),
                    peer.hitLineIndex(),
                    peer.match().rawLine(),
                    "同偏移多规则命中"
            ));
        }

        int confidence = primary.mappedRule().baseScore();
        String title = primary.match().title();

        // EXCLUDE 1：IN_TOC_SECTION
        if (toc != null && toc != TocRange.NOT_FOUND && toc.containsLine(lineIdx)) {
            evidence.add(new RuleHit(
                    CandidateRule.IN_TOC_SECTION, lineIdx, primary.match().rawLine(),
                    "行在目录段内（" + toc.startInclusive() + ".." + toc.endExclusive() + ")"
            ));
            confidence = 0; // 冲突熔断
        }

        // EXCLUDE 2：SHORT_BODY_AFTER_TITLE
        int bodyLen = contentCharsBelow(lines, lineIdx);
        if (bodyLen < SHORT_BODY_THRESHOLD_CHARS) {
            evidence.add(new RuleHit(
                    CandidateRule.SHORT_BODY_AFTER_TITLE, lineIdx, primary.match().rawLine(),
                    "后接正文仅 " + bodyLen + " 字符（阈值 " + SHORT_BODY_THRESHOLD_CHARS + "）"
            ));
            confidence = 0; // 冲突熔断
        }

        // offset 即 = lineStartOffsets[lineIdx]
        return ChapterBoundaryCandidate.builder()
                .chapterIndex(0) // 阶段 G 重编号
                .title(title)
                .startOffset(offset)
                .endOffset(offset) // 阶段 G 重算
                .confidence(confidence)
                .evidence(evidence)
                .build();
    }

    // ====================================================================
    // 阶段 F：CONTEXT_BOOST（短文集加成）
    // ====================================================================

    /**
     * 短文集加成：若 SHORT_STORY_TITLE 类型候选 ≥ 3 个，每个 SHORT_STORY_TITLE 候选 +15 置信度。
     * 上限：baseScore 75 + 15 = 90（与 CN_NUMBERED 系列齐平）。
     */
    private void applyCollectionBoost(List<ChapterBoundaryCandidate> candidates) {
        long count = candidates.stream()
                .filter(c -> c.getConfidence() > 0)
                .filter(c -> containsRule(c, CandidateRule.SHORT_STORY_TITLE))
                .count();
        if (count < SHORT_STORY_COLLECTION_THRESHOLD) return;

        for (int i = 0; i < candidates.size(); i++) {
            ChapterBoundaryCandidate c = candidates.get(i);
            if (c.getConfidence() == 0) continue;
            if (!containsRule(c, CandidateRule.SHORT_STORY_TITLE)) continue;
            candidates.set(i, c.withConfidence(c.getConfidence() + 15));
        }
    }

    private static boolean containsRule(ChapterBoundaryCandidate c, CandidateRule rule) {
        if (c.getEvidence() == null) return false;
        for (RuleHit h : c.getEvidence()) {
            if (h.rule() == rule) return true;
        }
        return false;
    }
}