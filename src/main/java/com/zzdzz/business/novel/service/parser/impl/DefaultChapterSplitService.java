package com.zzdzz.business.novel.service.parser.impl;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.zzdzz.ai.skill.engine.SkillEngine;
import com.zzdzz.ai.skill.model.SkillRequest;
import com.zzdzz.ai.skill.model.SkillResponse;
import com.zzdzz.business.novel.persistence.entity.NovelParseChapterDO;
import com.zzdzz.business.novel.persistence.entity.NovelParseJobDO;
import com.zzdzz.business.novel.persistence.mapper.NovelParseChapterMapper;
import com.zzdzz.business.novel.persistence.mapper.NovelParseJobMapper;
import com.zzdzz.business.novel.service.parser.ChapterSplitService;
import com.zzdzz.business.novel.service.parser.internal.AbstractParseStageService;
import com.zzdzz.business.novel.service.parser.internal.NovelParseJobUpdater;
import com.zzdzz.business.novel.service.parser.internal.ParseEventPublisher;
import com.zzdzz.business.novel.service.parser.internal.ParseStage;
import com.zzdzz.business.novel.service.parser.internal.StageExecutionResult;
import com.zzdzz.business.novel.service.parser.internal.candidate.CandidatePromptBuilder;
import com.zzdzz.business.novel.service.parser.internal.candidate.ChapterBoundaryCandidate;
import com.zzdzz.business.novel.service.parser.internal.candidate.ChapterBoundaryCandidateGenerator;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 切章阶段默认实现（整本一次传 LLM + 极简 prompt）。
 *
 * <h2>流程（2026-08-09 v6 Phase 2 接入 Layer 1 规则预筛）</h2>
 * <ol>
 *   <li>读取上传文件（M2.2 简化：临时目录硬编码）</li>
 *   <li><b>Layer 1</b>：{@link ChapterBoundaryCandidateGenerator} 规则预筛出候选清单（含证据链）</li>
 *   <li>LLM 验证：候选清单注入 prompt，LLM 仅"确认/修正/补漏"
 *       （fallback：LLM 失败时直接用候选清单 graceful degrade）</li>
 *   <li>解析 LLM 返回的 JSON 数组 [{title, startOffset, endOffset}]</li>
 *   <li>按 offset 从原文抽章节正文 → {@link NovelParseChapterDO}</li>
 *   <li>批量入库 + 发布 REVIEW_WAIT 事件</li>
 * </ol>
 *
 * <p>本期改用 tryGracefulDegrade 风格的代码路径：
 * <ul>
 *   <li><b>主路径</b>（v4 不变）：LLM 识别，保持原行为</li>
 *   <li><b>主路径 v6（本期）</b>：先规则预筛 → 候选注入 prompt → LLM 确认/修正</li>
 *   <li><b>降级路径</b>（本期）：LLM 失败/返回空 → 直接采纳候选清单</li>
 * </ul>
 *
 * @author novel-generator
 * @since 2026-08-08 (refactored 2026-08-09 v4 → v6 Phase 2)
 */
@Slf4j
@Service
public class DefaultChapterSplitService extends AbstractParseStageService implements ChapterSplitService {

    private static final String SKILL_CHAPTER_DETECT = "novel.parse.chapter-detect.v1";
    private static final Path TMP_DIR = Paths.get(System.getProperty("java.io.tmpdir", "C:/tmp"), "novel-parse");

    /**
     * 启用 Layer 1 预筛的总开关（v6 默认开）。
     * Phase 2 验证后保留；Phase 3 可由配置中心 / ai_skill_definition 接管。
     */
    private static final boolean LAYER1_ENABLED = true;

    /**
     * LLM 失败启用 graceful degrade 的总开关（v6 默认开）。
     */
    private static final boolean GRACEFUL_DEGRADE_ENABLED = true;

    private final NovelParseChapterMapper chapterMapper;
    private final ObjectMapper objectMapper;
    private final SkillEngine skillEngine;
    private final ChapterBoundaryCandidateGenerator candidateGenerator;
    private final CandidatePromptBuilder candidatePromptBuilder;

    @Autowired
    public DefaultChapterSplitService(NovelParseJobMapper jobMapper,
                                      ParseEventPublisher eventPublisher,
                                      NovelParseJobUpdater jobUpdater,
                                      NovelParseChapterMapper chapterMapper,
                                      ObjectMapper objectMapper,
                                      SkillEngine skillEngine) {
        this(jobMapper, eventPublisher, jobUpdater, chapterMapper, objectMapper, skillEngine,
                ChapterBoundaryCandidateGenerator.INSTANCE,
                new CandidatePromptBuilder(objectMapper));
    }

    /**
     * 测试 / 高级装配入口。
     */
    public DefaultChapterSplitService(NovelParseJobMapper jobMapper,
                                      ParseEventPublisher eventPublisher,
                                      NovelParseJobUpdater jobUpdater,
                                      NovelParseChapterMapper chapterMapper,
                                      ObjectMapper objectMapper,
                                      SkillEngine skillEngine,
                                      ChapterBoundaryCandidateGenerator candidateGenerator,
                                      CandidatePromptBuilder candidatePromptBuilder) {
        super(jobMapper, eventPublisher, jobUpdater);
        this.chapterMapper = chapterMapper;
        this.objectMapper = objectMapper;
        this.skillEngine = skillEngine;
        this.candidateGenerator = candidateGenerator;
        this.candidatePromptBuilder = candidatePromptBuilder;
    }

    @Override
    protected ParseStage currentStage() {
        return ParseStage.CHAPTER_SPLIT;
    }

    @Override
    protected ParseStage nextStageOnSuccess() {
        return ParseStage.REVIEW_WAITING;
    }

    @Override
    public StageExecutionResult doExecute(NovelParseJobDO job) {
        long jobId = job.getId();
        Path filePath = resolveFilePath(jobId);
        if (!Files.exists(filePath)) {
            return StageExecutionResult.failure(
                    "NOVEL_PARSE_FILE_NOT_FOUND",
                    "切章文件不存在: " + filePath);
        }
        log.info("[Parse/Split] jobId={} 开始切章：file={}", jobId, filePath);

        // 1. 读全文
        String fullText;
        try (InputStream in = new FileInputStream(filePath.toFile())) {
            fullText = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            log.error("[Parse/Split] jobId={} 读取文件失败", jobId, e);
            return StageExecutionResult.failure(
                    "NOVEL_PARSE_FILE_READ_FAILED",
                    "读取文件失败: " + e.getMessage());
        }
        log.info("[Parse/Split] jobId={} 文件已读：totalChars={}", jobId, fullText.length());

        // 2. Layer 1 规则预筛（v6 Phase 2 新增）
        List<ChapterBoundaryCandidate> candidates = LAYER1_ENABLED
                ? candidateGenerator.generate(fullText)
                : List.of();
        log.info("[Parse/Split] jobId={} Layer 1 预筛完成：候选 {} 条 (有效 confidence>0: {})",
                jobId, candidates.size(),
                candidates.stream().filter(c -> c.getConfidence() > 0).count());

        // 3. 整本传给 LLM（候选清单注入 prompt），让 LLM 确认/修正
        List<ChapterBoundary> boundaries;
        boolean llmDegraded = false;
        try {
            if (!candidates.isEmpty()) {
                boundaries = invokeChapterDetectWithCandidates(jobId, fullText, candidates);
            } else {
                // 没候选时退化到老路径（v4 行为），保证零候选边界情况
                boundaries = invokeChapterDetect(jobId, fullText);
            }
        } catch (RuntimeException e) {
            log.warn("[Parse/Split] jobId={} LLM 章节识别失败: {}", jobId, e.getMessage());
            if (GRACEFUL_DEGRADE_ENABLED && !candidates.isEmpty()) {
                log.warn("[Parse/Split] jobId={} 启用 graceful degrade：用候选清单 {} 条替代 LLM",
                        jobId, candidates.size());
                boundaries = candidatesToBoundaries(candidates);
                llmDegraded = true;
            } else {
                log.error("[Parse/Split] jobId={} LLM 章节识别失败", jobId, e);
                return StageExecutionResult.failure(
                        "NOVEL_PARSE_CHAPTER_DETECT_FAILED",
                        "LLM 章节识别失败: " + e.getMessage());
            }
        }
        log.info("[Parse/Split] jobId={} 章节边界就绪：{} 章 (degraded={})",
                jobId, boundaries.size(), llmDegraded);

        if (boundaries.isEmpty()) {
            return StageExecutionResult.failure(
                    "NOVEL_PARSE_NO_CHAPTER_DETECTED",
                    llmDegraded
                            ? "规则预筛 + LLM 都未识别到任何章节"
                            : "LLM 未识别到任何章节");
        }

        // 3. 按 offset 抽章节正文
        List<NovelParseChapterDO> chapters = assembleChapters(jobId, fullText, boundaries);
        log.info("[Parse/Split] jobId={} 拼装完成：{} 章", jobId, chapters.size());

        if (chapters.isEmpty()) {
            return StageExecutionResult.failure(
                    "NOVEL_PARSE_NO_CHAPTER_DETECTED",
                    "拼装后无有效章节（offset 全部无效）");
        }

        // 4. 批量入库
        for (NovelParseChapterDO chapter : chapters) {
            chapterMapper.insert(chapter);
        }
        log.info("[Parse/Split] jobId={} 切章完成：共 {} 章", jobId, chapters.size());

        // 5. 发布 REVIEW_WAIT 事件
        OffsetDateTime deadline = OffsetDateTime.now().plusSeconds(30);
        eventPublisher.publishReviewWait(jobId, deadline, buildChaptersPayload(chapters));
        log.info("[Parse/Split] jobId={} 进入审核等待，deadline={}", jobId, deadline);

        return StageExecutionResult.success();
    }

    // ============================================================
    // LLM 调用与 JSON 解析（极简版）
    // ============================================================

    public record ChapterBoundary(int chapterIndex, String title,
                                   int startOffsetInText, int endOffsetInText) {
    }

    /**
     * 用 Layer 1 候选清单注入 prompt，再交给 LLM 做确认/修正/补漏。
     *
     * <p>prompt 形态：{@code <suggested_chapter_boundaries>...</suggested_chapter_boundaries>
     * <full_text>...</full_text>} —— 让 LLM 明确知道"下面有上下文"。
     *
     * <p>v6 Phase 2 实现：候选清单序列化进 userInput 头部（prompt 模板无需改）。
     * Phase 3 候选版本升级到 vars["candidatesJson"] 由模板 ${} 替换。
     *
     * @return LLM 修正后的章节边界
     * @throws RuntimeException LLM 调用失败 / JSON 解析失败（由 graceful degrade 兜底）
     */
    List<ChapterBoundary> invokeChapterDetectWithCandidates(long jobId, String fullText,
                                                             List<ChapterBoundaryCandidate> candidates) {
        String prefix = candidatePromptBuilder.buildXmlBlock(candidates);
        String composite = prefix + fullText + CandidatePromptBuilder.getXmlBlockSuffix();
        log.info("[Parse/Split] jobId={} 候选清单注入 prompt: prefix={}B fullText={}B candidates={}",
                jobId, prefix.length(), fullText.length(), candidates.size());

        NovelParseJobDO job = jobMapper.selectById(jobId);
        SkillRequest request = SkillRequest.builder()
                .skillCode(SKILL_CHAPTER_DETECT)
                .userInput(composite)
                .var("candidatesJson", candidatePromptBuilder.asJsonArray(candidates))
                .modelId(resolveLlmModelId(job))
                .userId(creatorUserId(job))
                .build();
        SkillResponse response = skillEngine.invoke(request);
        return parseChapterDetectResponse(response.getContent());
    }

    /**
     * 把 Layer 1 候选直接转为 ChapterBoundary（graceful degrade 路径）。
     *
     * <p>Phase 2 行为：1:1 复制候选；过滤 confidence &lt;= 0 的（被 EXCLUDE 的）。
     * Phase 3 增强：写 evidenceJson 到 audit log（不在 DO 上）。
     */
    List<ChapterBoundary> candidatesToBoundaries(List<ChapterBoundaryCandidate> candidates) {
        return candidates.stream()
                .filter(c -> c.getConfidence() > 0)
                .map(c -> new ChapterBoundary(
                        c.getChapterIndex(),
                        c.getTitle(),
                        c.getStartOffset(),
                        c.getEndOffset()))
                .toList();
    }

    /**
     * 整本传给 LLM，让它识别所有章节。
     *
     * <p>prompt 极简：直接问"有几章 + 分割点"，让 LLM 自行处理。</p>
     */
    List<ChapterBoundary> invokeChapterDetect(long jobId, String fullText) {
        NovelParseJobDO job = jobMapper.selectById(jobId);
        SkillRequest request = SkillRequest.builder()
                .skillCode(SKILL_CHAPTER_DETECT)
                .userInput(fullText)
                .modelId(resolveLlmModelId(job))
                .userId(creatorUserId(job))
                .build();
        SkillResponse response = skillEngine.invoke(request);

        // 调试：dump LLM 原始响应（解析失败时也需要看到）
        String raw = response.getContent();
        String safeHead = raw == null ? "<null>" :
                raw.substring(0, Math.min(500, raw.length()))
                        .replace('\n', ' ').replace('\r', ' ').replace('\t', ' ');
        log.info("[Parse/Split] LLM 响应：len={} head=[{}]", raw == null ? 0 : raw.length(), safeHead);

        return parseChapterDetectResponse(raw);
    }

    /**
     * 解析 LLM 返回的 JSON 数组 [{title, startOffset, endOffset}]。
     *
     * <p>兼容：纯数组 / 对象含 chapters 数组 / markdown ``` 包裹（剥一次）。</p>
     */
    List<ChapterBoundary> parseChapterDetectResponse(String content) {
        if (content == null || content.isBlank()) {
            throw new RuntimeException("LLM 返回内容为空");
        }
        String json = stripMarkdownFence(content);

        JsonNode root = null;
        try {
            root = objectMapper.readTree(json);
        } catch (Exception first) {
            // 兜底 1：LLM 输出 "<think>...</think>" CoT 思考，跳到 </think> 后
            int afterThink = json.indexOf("</think>");
            if (afterThink >= 0) {
                String afterThinkJson = json.substring(afterThink + "</think>".length());
                try {
                    root = objectMapper.readTree(stripMarkdownFence(afterThinkJson));
                    log.info("[Parse/Split] 兜底 1 抽取成功（剥离 <think> 后）");
                } catch (Exception second) {
                    // 继续走兜底 2
                }
            }
            if (root == null) {
                // 兜底 2：LLM 输出 "散文 + JSON + 散文"，尝试找首个 [ 或 { 起始
                int firstOpen = indexOfFirstOpenBracket(json);
                if (firstOpen > 0) {
                    String fallback = json.substring(firstOpen);
                    try {
                        root = objectMapper.readTree(fallback);
                        log.info("[Parse/Split] 兜底 2 抽取成功：从位置 {} 开始", firstOpen);
                    } catch (Exception third) {
                        logFailHead(json, first);
                        throw new RuntimeException("LLM 返回 JSON 解析失败（含兜底）: " + first.getMessage());
                    }
                } else {
                    logFailHead(json, first);
                    throw new RuntimeException("LLM 返回 JSON 解析失败: " + first.getMessage());
                }
            }
        }

        JsonNode chaptersNode = root.isArray() ? root : root.path("chapters");
        if (!chaptersNode.isArray()) {
            throw new RuntimeException("LLM 返回既不是 JSON 数组也不含 chapters 数组");
        }

        List<ChapterBoundary> result = new ArrayList<>();
        for (JsonNode node : chaptersNode) {
            String title = node.path("title").asText("");
            int startOffset = node.path("startOffset").asInt(-1);
            int endOffset = node.path("endOffset").asInt(-1);
            if (title.isEmpty() || startOffset < 0 || endOffset <= startOffset) {
                log.warn("[Parse/Split] LLM 返回章节字段不完整，跳过: {}", node);
                continue;
            }
            result.add(new ChapterBoundary(0, title, startOffset, endOffset));
        }
        return result;
    }

    /**
     * 剥掉 markdown ```json ... ``` 包裹（如果 LLM 听话地加了）。
     */
    private static String stripMarkdownFence(String content) {
        String text = content.trim();
        if (text.startsWith("```")) {
            int firstNewline = text.indexOf('\n');
            if (firstNewline > 0) {
                text = text.substring(firstNewline + 1);
            }
            int lastFence = text.lastIndexOf("```");
            if (lastFence > 0) {
                text = text.substring(0, lastFence);
            }
            text = text.trim();
        }
        return text;
    }

    /**
     * 找首个 { 或 [（用于 LLM 输出"散文 + JSON"时定位 JSON 起始）。
     * 不处理嵌套配对 —— 直接截到末尾交给 Jackson（Jackson 会找到最近的合法 JSON）。
     */
    private static int indexOfFirstOpenBracket(String text) {
        int brace = text.indexOf('{');
        int bracket = text.indexOf('[');
        if (brace < 0) return bracket;
        if (bracket < 0) return brace;
        return Math.min(brace, bracket);
    }

    /**
     * 失败日志：dump LLM 原始返回头部（脱敏换行）。
     */
    private void logFailHead(String json, Exception e) {
        String safeHead = json.substring(0, Math.min(300, json.length()))
                .replace('\n', ' ').replace('\r', ' ').replace('\t', ' ');
        log.error("[Parse/Split] LLM 返回 JSON 解析失败: {} | head=[{}]", e.getMessage(), safeHead);
    }

    // ============================================================
    // 拼装章节
    // ============================================================

    List<NovelParseChapterDO> assembleChapters(long jobId, String fullText,
                                                List<ChapterBoundary> boundaries) {
        List<NovelParseChapterDO> result = new ArrayList<>();
        int textLen = fullText.length();
        int chapterNo = 0;
        for (ChapterBoundary b : boundaries) {
            int start = Math.max(0, b.startOffsetInText());
            int end = Math.min(textLen, b.endOffsetInText());
            if (end <= start) {
                log.warn("[Parse/Split] jobId={} chapter='{}' offset 范围无效 [{}-{}]，跳过",
                        jobId, b.title(), start, end);
                continue;
            }
            String content = fullText.substring(start, end);
            chapterNo++;
            NovelParseChapterDO chapter = new NovelParseChapterDO();
            chapter.setJobId(jobId);
            chapter.setChapterIndex(chapterNo);
            chapter.setChapterTitle(b.title());
            chapter.setChapterContent(content);
            chapter.setCharCount(content.length());
            chapter.setStartOffset((long) start);
            chapter.setEndOffset((long) end);
            result.add(chapter);
        }
        return result;
    }

    private ObjectNode buildChaptersPayload(List<NovelParseChapterDO> chapters) {
        ObjectNode payload = objectMapper.createObjectNode();
        ArrayNode arr = payload.putArray("chapters");
        for (NovelParseChapterDO c : chapters) {
            ObjectNode n = arr.addObject();
            n.put("chapterIndex", c.getChapterIndex());
            n.put("chapterTitle", c.getChapterTitle());
            n.put("charCount", c.getCharCount());
            n.put("startOffset", c.getStartOffset());
            n.put("endOffset", c.getEndOffset());
        }
        return payload;
    }

    Path resolveFilePath(long jobId) {
        return TMP_DIR.resolve(jobId + ".txt");
    }
}
