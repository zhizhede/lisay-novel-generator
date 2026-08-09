package com.zzdzz.business.novel.service.parser.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zzdzz.ai.skill.engine.SkillEngine;
import com.zzdzz.ai.skill.model.SkillRequest;
import com.zzdzz.ai.skill.model.SkillResponse;
import com.zzdzz.business.novel.persistence.entity.NovelParseChapterDO;
import com.zzdzz.business.novel.persistence.entity.NovelParseJobDO;
import com.zzdzz.business.novel.persistence.mapper.NovelParseChapterMapper;
import com.zzdzz.business.novel.persistence.mapper.NovelParseJobMapper;
import com.zzdzz.business.novel.service.parser.internal.NovelParseJobUpdater;
import com.zzdzz.business.novel.service.parser.internal.ParseEventPublisher;
import com.zzdzz.business.novel.service.parser.internal.ParseStage;
import com.zzdzz.business.novel.service.parser.internal.StageExecutionResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.OffsetDateTime;
import java.util.List;


import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * 切章服务单元测试（v4 极简版：整本一次传 LLM）。
 */
@DisplayName("切章服务（v4 极简）")
class DefaultChapterSplitServiceTest {

    private NovelParseJobMapper jobMapper;
    private NovelParseChapterMapper chapterMapper;
    private ParseEventPublisher eventPublisher;
    private NovelParseJobUpdater jobUpdater;
    private ObjectMapper objectMapper;
    private SkillEngine skillEngine;
    private DefaultChapterSplitService service;

    @BeforeEach
    void setUp() {
        jobMapper = mock(NovelParseJobMapper.class);
        chapterMapper = mock(NovelParseChapterMapper.class);
        eventPublisher = mock(ParseEventPublisher.class);
        jobUpdater = mock(NovelParseJobUpdater.class);
        objectMapper = new ObjectMapper();
        skillEngine = mock(SkillEngine.class);
        service = new DefaultChapterSplitService(jobMapper, eventPublisher, jobUpdater,
                chapterMapper, objectMapper, skillEngine);
    }

    // ===== parseChapterDetectResponse =====

    @Test
    @DisplayName("parseChapterDetectResponse：标准 JSON 数组 → 边界列表")
    void parseStandardArray() {
        String llmJson = """
                [
                  {"title": "Dagon", "startOffset": 50, "endOffset": 12500},
                  {"title": "Celephas", "startOffset": 12550, "endOffset": 15800}
                ]
                """;
        var boundaries = service.parseChapterDetectResponse(llmJson);
        assertEquals(2, boundaries.size());
        assertEquals("Dagon", boundaries.get(0).title());
        assertEquals(50, boundaries.get(0).startOffsetInText());
        assertEquals(12500, boundaries.get(0).endOffsetInText());
    }

    @Test
    @DisplayName("parseChapterDetectResponse：对象含 chapters → 兼容")
    void parseObjectWithChaptersArray() {
        String llmJson = """
                {"chapters": [
                  {"title": "Dagon", "startOffset": 0, "endOffset": 1500}
                ]}
                """;
        var boundaries = service.parseChapterDetectResponse(llmJson);
        assertEquals(1, boundaries.size());
        assertEquals("Dagon", boundaries.get(0).title());
    }

    @Test
    @DisplayName("parseChapterDetectResponse：markdown 包裹 → 自动剥离")
    void parseMarkdownFence() {
        String llmJson = """
                ```json
                [{"title": "Dagon", "startOffset": 0, "endOffset": 1500}]
                ```
                """;
        var boundaries = service.parseChapterDetectResponse(llmJson);
        assertEquals(1, boundaries.size());
        assertEquals("Dagon", boundaries.get(0).title());
    }

    @Test
    @DisplayName("parseChapterDetectResponse：缺字段章节 → 跳过该条")
    void parseSkipInvalidEntry() {
        String llmJson = """
                [
                  {"title": "Valid", "startOffset": 0, "endOffset": 1000},
                  {"title": "", "startOffset": 0, "endOffset": 1000},
                  {"title": "InvalidEnd", "startOffset": 2000, "endOffset": 1000}
                ]
                """;
        var boundaries = service.parseChapterDetectResponse(llmJson);
        assertEquals(1, boundaries.size());
        assertEquals("Valid", boundaries.get(0).title());
    }

    @Test
    @DisplayName("parseChapterDetectResponse：空 / null / 非 JSON → 抛异常")
    void parseEmptyOrInvalid() {
        assertThrows(RuntimeException.class,
                () -> service.parseChapterDetectResponse(""));
        assertThrows(RuntimeException.class,
                () -> service.parseChapterDetectResponse(null));
        assertThrows(RuntimeException.class,
                () -> service.parseChapterDetectResponse("not json"));
    }

    @Test
    @DisplayName("parseChapterDetectResponse：混杂散文 + JSON → 兜底抽取")
    void parseMixedTextAndJson() {
        // LLM 偶尔输出"散文说明 + JSON + 散文总结"
        String messy = """
                Here is the chapter analysis:

                [
                  {"title": "Dagon", "startOffset": 0, "endOffset": 1500},
                  {"title": "Celephas", "startOffset": 1500, "endOffset": 3000}
                ]

                Hope this helps!
                """;
        var boundaries = service.parseChapterDetectResponse(messy);
        assertEquals(2, boundaries.size());
        assertEquals("Dagon", boundaries.get(0).title());
    }

    @Test
    @DisplayName("parseChapterDetectResponse：LLM <think> CoT → 兜底剥离")
    void parseThinkTags() {
        // MiniMax-M3 在 response 开头输出 <think>...</think> 思考过程
        String withThink = """
                <think>Let me analyze this novel carefully...
                1. First chapter is Dagon
                2. Second chapter is Celephas
                </think>
                [{"title": "Dagon", "startOffset": 0, "endOffset": 1500}]
                """;
        var boundaries = service.parseChapterDetectResponse(withThink);
        assertEquals(1, boundaries.size());
        assertEquals("Dagon", boundaries.get(0).title());
    }

    // ===== assembleChapters =====

    @Test
    @DisplayName("assembleChapters：按 offset 抽正文 + chapterIndex 递增")
    void assembleChaptersStandard() {
        String fullText = "ABCDEFGHIJ".repeat(10);
        var boundaries = List.of(
                new DefaultChapterSplitService.ChapterBoundary(0, "第1章", 0, 30),
                new DefaultChapterSplitService.ChapterBoundary(0, "第2章", 30, 70),
                new DefaultChapterSplitService.ChapterBoundary(0, "第3章", 70, 100)
        );
        var chapters = service.assembleChapters(100L, fullText, boundaries);
        assertEquals(3, chapters.size());
        assertEquals(1, chapters.get(0).getChapterIndex());
        assertEquals(30, chapters.get(0).getChapterContent().length());
        assertEquals(2, chapters.get(1).getChapterIndex());
        assertEquals(40, chapters.get(1).getChapterContent().length());
        assertEquals(3, chapters.get(2).getChapterIndex());
    }

    @Test
    @DisplayName("assembleChapters：offset 越界 → 截断；反向 → 跳过")
    void assembleChaptersOffsetOutOfRange() {
        String fullText = "ABCDEFGHIJ";
        var boundaries = List.of(
                new DefaultChapterSplitService.ChapterBoundary(0, "正常", 0, 5),
                new DefaultChapterSplitService.ChapterBoundary(0, "越界", 5, 1000),
                new DefaultChapterSplitService.ChapterBoundary(0, "反向", 8, 5)
        );
        var chapters = service.assembleChapters(100L, fullText, boundaries);
        assertEquals(2, chapters.size());
        assertEquals("正常", chapters.get(0).getChapterTitle());
        assertEquals("越界", chapters.get(1).getChapterTitle());
    }

    // ===== doExecute 集成 =====

    @Test
    @DisplayName("doExecute：成功路径 → 入库 + REVIEW_WAIT 事件")
    void executeSuccess() throws IOException {
        long jobId = 100L;
        Path serviceTmp = service.resolveFilePath(jobId);
        Files.createDirectories(serviceTmp.getParent());
        Files.writeString(serviceTmp, "AAAAA".repeat(100));

        NovelParseJobDO job = new NovelParseJobDO();
        job.setId(jobId);
        job.setProjectId(1L);
        when(jobMapper.selectById(jobId)).thenReturn(job);

        String llmJson = """
                [
                  {"title": "Dagon", "startOffset": 0, "endOffset": 250},
                  {"title": "Celephas", "startOffset": 250, "endOffset": 500}
                ]
                """;
        when(skillEngine.invoke(any(SkillRequest.class)))
                .thenReturn(SkillResponse.builder().content(llmJson).build());

        StageExecutionResult result = service.doExecute(job);
        assertTrue(result.isSuccess(), "应成功，实际: " + result.getErrorMessage());
        verify(chapterMapper, times(2)).insert(any(NovelParseChapterDO.class));
        verify(eventPublisher).publishReviewWait(eq(jobId), any(OffsetDateTime.class), any());
        Files.deleteIfExists(serviceTmp);
    }

    @Test
    @DisplayName("doExecute：文件不存在 → 失败 NOVEL_PARSE_FILE_NOT_FOUND")
    void executeFileNotFound() {
        long jobId = 999L;
        NovelParseJobDO job = new NovelParseJobDO();
        job.setId(jobId);
        when(jobMapper.selectById(jobId)).thenReturn(job);

        StageExecutionResult result = service.doExecute(job);
        assertFalse(result.isSuccess());
        assertEquals("NOVEL_PARSE_FILE_NOT_FOUND", result.getErrorCode());
        verify(chapterMapper, never()).insert(any(NovelParseChapterDO.class));
    }

    @Test
    @DisplayName("doExecute：LLM 空返回 → 失败 NOVEL_PARSE_CHAPTER_DETECT_FAILED")
    void executeLLMEmpty() throws IOException {
        long jobId = 200L;
        Path serviceTmp = service.resolveFilePath(jobId);
        Files.createDirectories(serviceTmp.getParent());
        Files.writeString(serviceTmp, "任意文本");

        NovelParseJobDO job = new NovelParseJobDO();
        job.setId(jobId);
        when(jobMapper.selectById(jobId)).thenReturn(job);
        when(skillEngine.invoke(any(SkillRequest.class)))
                .thenReturn(SkillResponse.builder().content("").build());

        StageExecutionResult result = service.doExecute(job);
        assertFalse(result.isSuccess());
        assertEquals("NOVEL_PARSE_CHAPTER_DETECT_FAILED", result.getErrorCode());
        Files.deleteIfExists(serviceTmp);
    }

    @Test
    @DisplayName("doExecute：LLM 返回 [] → 失败 NOVEL_PARSE_NO_CHAPTER_DETECTED")
    void executeNoChapter() throws IOException {
        long jobId = 300L;
        Path serviceTmp = service.resolveFilePath(jobId);
        Files.createDirectories(serviceTmp.getParent());
        Files.writeString(serviceTmp, "没有任何章节标记");

        NovelParseJobDO job = new NovelParseJobDO();
        job.setId(jobId);
        when(jobMapper.selectById(jobId)).thenReturn(job);
        when(skillEngine.invoke(any(SkillRequest.class)))
                .thenReturn(SkillResponse.builder().content("[]").build());

        StageExecutionResult result = service.doExecute(job);
        assertFalse(result.isSuccess());
        assertEquals("NOVEL_PARSE_NO_CHAPTER_DETECTED", result.getErrorCode());
        Files.deleteIfExists(serviceTmp);
    }

    @Test
    @DisplayName("currentStage / nextStageOnSuccess 返回正确")
    void stageMapping() {
        assertEquals(ParseStage.CHAPTER_SPLIT, service.currentStage());
        assertEquals(ParseStage.REVIEW_WAITING, service.nextStageOnSuccess());
    }

    // =========================================================================
    // Phase 2 新增：Layer 1 候选注入 + Graceful Degrade 路径
    // 设计稿 §6 I-01/I-02：候选清单注入 prompt / LLM 失败降级
    // =========================================================================

    @Test
    @DisplayName("I-01 invokeChapterDetectWithCandidates：候选清单注入 userInput，vars 含 candidatesJson")
    void invokeWithCandidates_injectsPromptAndVars() {
        // 准备：构造测试 fullText + 候选（每章 ≥ 500 字符正文以满足 v0.2 SHORT_BODY 阈值）
        String fullText = "第1章 序\n\n" + "甲乙丙丁戊己庚辛壬癸".repeat(60) + "\n\n"
                + "第2章 二\n\n" + "甲乙丙丁戊己庚辛壬癸".repeat(60) + "\n";
        var candidates = com.zzdzz.business.novel.service.parser.internal.candidate
                .ChapterBoundaryCandidateGenerator.INSTANCE.generate(fullText).stream()
                .filter(c -> c.getConfidence() > 0)
                .toList();
        assertFalse(candidates.isEmpty(), "测试预置条件：候选清单非空");

        // 用 ArgumentCaptor 抓住 SkillRequest
        org.mockito.ArgumentCaptor<SkillRequest> reqCaptor =
                org.mockito.ArgumentCaptor.forClass(SkillRequest.class);
        when(skillEngine.invoke(reqCaptor.capture()))
                .thenReturn(SkillResponse.builder().content("[]").build());

        // 调用
        var boundaries = service.invokeChapterDetectWithCandidates(1L, fullText, candidates);

        // 1. 验证 userInput 注入了 XML 包裹
        SkillRequest actualReq = reqCaptor.getValue();
        String userInput = actualReq.getUserInput();
        assertTrue(userInput.startsWith("<suggested_chapter_boundaries>"),
                "userInput 应以候选 XML 段开头");
        assertTrue(userInput.endsWith("</full_text>"),
                "userInput 应以 </full_text> 结尾");
        assertTrue(userInput.contains(fullText),
                "userInput 应包含原始全文");
        assertTrue(userInput.contains("\"title\""),
                "userInput 应包含 JSON 数组内 title 字段");

        // 2. 验证 vars.candidatesJson 非空且含有效 JSON
        assertTrue(actualReq.getVars().containsKey("candidatesJson"));
        String candidatesJson = actualReq.getVars().get("candidatesJson");
        assertTrue(candidatesJson.startsWith("["), "candidatesJson 应是 JSON 数组");
        assertTrue(candidatesJson.contains("\"title\""), "candidatesJson 含 title 字段");
        assertTrue(candidatesJson.contains("\"confidence\""), "candidatesJson 含 confidence 字段");

        // 3. 解析可能为 []（mock 返回），无 throw 即通过
        assertNotNull(boundaries);
    }

    @Test
    @DisplayName("I-02 candidatesToBoundaries：filter confidence<=0，1:1 复制候选")
    void candidatesToBoundaries_filtersAndCopies() {
        // 准备 3 条候选，2 条 confidence>0，1 条 confidence==0
        var c1 = com.zzdzz.business.novel.service.parser.internal.candidate.ChapterBoundaryCandidate
                .builder().chapterIndex(1).title("A").startOffset(0).endOffset(100).confidence(80).evidence(List.of()).build();
        var c2 = com.zzdzz.business.novel.service.parser.internal.candidate.ChapterBoundaryCandidate
                .builder().chapterIndex(2).title("B").startOffset(100).endOffset(200).confidence(90).evidence(List.of()).build();
        var c3 = com.zzdzz.business.novel.service.parser.internal.candidate.ChapterBoundaryCandidate
                .builder().chapterIndex(3).title("C").startOffset(200).endOffset(300).confidence(0).evidence(List.of()).build();

        var boundaries = service.candidatesToBoundaries(List.of(c1, c2, c3));

        assertEquals(2, boundaries.size(), "过滤后剩 2 条");
        assertEquals("A", boundaries.get(0).title());
        assertEquals("B", boundaries.get(1).title());
        assertEquals(0, boundaries.get(0).startOffsetInText());
        assertEquals(100, boundaries.get(0).endOffsetInText());
        assertEquals(1, boundaries.get(0).chapterIndex());
    }

    @Test
    @DisplayName("I-03 doExecute：LLM 抛异常 → graceful degrade 用 Layer 1 候选")
    void doExecute_gracefulDegrade() throws IOException {
        // 写临时文件
        long jobId = 999L;
        Path tmpFile = service.resolveFilePath(jobId);
        Files.createDirectories(tmpFile.getParent());
        String fullText = "第1章 A\n\n" + "甲乙".repeat(200) + "\n\n"
                + "第2章 B\n\n" + "乙丙".repeat(200) + "\n";
        Files.writeString(tmpFile, fullText);

        // 准备 job
        var job = new com.zzdzz.business.novel.persistence.entity.NovelParseJobDO();
        job.setId(jobId);
        when(jobMapper.selectById(jobId)).thenReturn(job);

        // Mock SkillEngine 抛 RuntimeException（让 graceful degrade 触发）
        when(skillEngine.invoke(any(SkillRequest.class)))
                .thenThrow(new RuntimeException("Mock LLM 调用失败"));

        // 执行
        StageExecutionResult result = service.doExecute(job);

        // 验证：graceful degrade 应让流程成功
        assertTrue(result.isSuccess(),
                "Layer 1 候选有效时，LLM 抛异常应 graceful degrade 成功，但 got: " + result);
        verify(chapterMapper, atLeastOnce()).insert(any(NovelParseChapterDO.class));

        Files.deleteIfExists(tmpFile);
    }

    @Test
    @DisplayName("I-04 doExecute：LLM 与候选都失败 → failure 不再退化")
    void doExecute_noFallbackWhenBothFail() throws IOException {
        // LAYER1_ENABLED 时仍能验证"无候选时直接 fail"路径：
        // 构造一个纯文本，让 Generator 必然返回空列表（如全英文无章节标记）
        long jobId = 1000L;
        Path tmpFile = service.resolveFilePath(jobId);
        Files.createDirectories(tmpFile.getParent());
        Files.writeString(tmpFile, "just some random text without chapter markers. "
                + "And no newline anywhere really.");

        var job = new com.zzdzz.business.novel.persistence.entity.NovelParseJobDO();
        job.setId(jobId);
        when(jobMapper.selectById(jobId)).thenReturn(job);

        when(skillEngine.invoke(any(SkillRequest.class)))
                .thenThrow(new RuntimeException("Mock LLM 调用失败"));

        StageExecutionResult result = service.doExecute(job);

        // 既无候选又 LLM 抛异常 → NOVEL_PARSE_CHAPTER_DETECT_FAILED
        assertFalse(result.isSuccess());
        assertEquals("NOVEL_PARSE_CHAPTER_DETECT_FAILED", result.getErrorCode());

        Files.deleteIfExists(tmpFile);
    }

    // =========================================================================
    // Phase 3 新增：v6 skill prompt + LLM 四种返回路径
    // 设计稿 §8 Phase 2：候选清单 → LLM 确认/修正/补漏/移除
    // =========================================================================

    @Test
    @DisplayName("I-05 LLM 路径A · 确认候选：LLM 直接返回 Layer 1 候选的精确修正")
    void llmConfirmsCandidates() {
        // 准备 fullText + 候选（每章 ≥ 500 字符正文以满足 v0.2 SHORT_BODY 阈值）
        String bodyChapter = "甲乙丙丁戊己庚辛壬癸".repeat(60); // 10 × 60 = 600 字符
        String fullText = "第1章 一\n\n" + bodyChapter + "\n\n"
                + "第2章 二\n\n" + bodyChapter + "\n\n"
                + "第3章 三\n\n" + bodyChapter + "\n";
        var candidates = com.zzdzz.business.novel.service.parser.internal.candidate
                .ChapterBoundaryCandidateGenerator.INSTANCE.generate(fullText).stream()
                .filter(c -> c.getConfidence() > 0)
                .toList();
        System.out.println("[I-05] candidates.size=" + candidates.size());
        candidates.forEach(c -> System.out.printf("  conf=%d offset=%d title=%s%n",
                c.getConfidence(), c.getStartOffset(), c.getTitle()));
        assertEquals(3, candidates.size(), "预置条件: 3 条候选 (fullText.length=" + fullText.length() + ")");

        // LLM 返回精确修正（offset 与候选一致）
        String llmJson = "[{\"title\":\"第1章 一\",\"startOffset\":0,\"endOffset\":140},"
                + "{\"title\":\"第2章 二\",\"startOffset\":140,\"endOffset\":280},"
                + "{\"title\":\"第3章 三\",\"startOffset\":280,\"endOffset\":420}]";
        when(skillEngine.invoke(any(SkillRequest.class)))
                .thenReturn(SkillResponse.builder().content(llmJson).build());

        var boundaries = service.invokeChapterDetectWithCandidates(1L, fullText, candidates);

        assertEquals(3, boundaries.size(), "LLM 确认后应保留 3 条");
        assertEquals("第1章 一", boundaries.get(0).title());
        assertEquals("第3章 三", boundaries.get(2).title());
    }

    @Test
    @DisplayName("I-06 LLM 路径B · 修正标题：LLM 修正 title（去除冗余空格/拼写错误）")
    void llmAdjustsTitle() {
        String bodyChapter = "甲乙丙丁戊己庚辛壬癸".repeat(60);
        String fullText = "第1章 一\n\n" + bodyChapter + "\n\n"
                + "第2章 二\n\n" + bodyChapter + "\n";
        var candidates = com.zzdzz.business.novel.service.parser.internal.candidate
                .ChapterBoundaryCandidateGenerator.INSTANCE.generate(fullText).stream()
                .filter(c -> c.getConfidence() > 0)
                .toList();
        assertEquals(2, candidates.size());

        // LLM 调整 title（保留 offset，规范化 title）
        String llmJson = "[{\"title\":\"第一章 起始\",\"startOffset\":0,\"endOffset\":130},"
                + "{\"title\":\"第二章 承接\",\"startOffset\":130,\"endOffset\":260}]";
        when(skillEngine.invoke(any(SkillRequest.class)))
                .thenReturn(SkillResponse.builder().content(llmJson).build());

        var boundaries = service.invokeChapterDetectWithCandidates(2L, fullText, candidates);

        assertEquals(2, boundaries.size());
        assertEquals("第一章 起始", boundaries.get(0).title(), "title 应被 LLM 修正");
    }

    @Test
    @DisplayName("I-07 LLM 路径C · 补漏：LLM 添加 Layer 1 漏掉的章节（如\"序章\"）")
    void llmAddsMissedChapter() {
        // 文本里有 3 章，但 LLM 应当能识别"序章"在最开始
        String bodyChapter = "甲乙丙丁戊己庚辛壬癸".repeat(60);
        String fullText = "序章\n\n" + bodyChapter + "\n\n"
                + "第1章 一\n\n" + bodyChapter + "\n\n"
                + "第2章 二\n\n" + bodyChapter + "\n";
        var candidates = com.zzdzz.business.novel.service.parser.internal.candidate
                .ChapterBoundaryCandidateGenerator.INSTANCE.generate(fullText).stream()
                .filter(c -> c.getConfidence() > 0)
                .toList();
        // Layer 1 通常能识别"序章"(CN_SPECIAL baseScore=80)，因此这里只验证：
        // 1) LLM 接受候选清单后输出 3 条
        // 2) 序章在最前
        // Phase 4 backlog：构造 Layer 1 必然漏识别的文本场景

        // LLM 输出 3 条（多识别了 1 个"序章"）
        String llmJson = "[{\"title\":\"序章\",\"startOffset\":0,\"endOffset\":130},"
                + "{\"title\":\"第1章 一\",\"startOffset\":130,\"endOffset\":260},"
                + "{\"title\":\"第2章 二\",\"startOffset\":260,\"endOffset\":390}]";
        when(skillEngine.invoke(any(SkillRequest.class)))
                .thenReturn(SkillResponse.builder().content(llmJson).build());

        var boundaries = service.invokeChapterDetectWithCandidates(3L, fullText, candidates);

        assertEquals(3, boundaries.size(), "LLM 输出 3 条（序章 + 第1章 + 第2章）");
        assertEquals("序章", boundaries.get(0).title(), "序章应在最前");
    }

    @Test
    @DisplayName("I-08 LLM 路径D · 移除假阳性：LLM 删除误识别（如封面/译者/版权）")
    void llmRemovesFalsePositives() {
        String bodyChapter = "甲乙丙丁戊己庚辛壬癸".repeat(60);
        String fullText = "第1章 一\n\n" + bodyChapter + "\n\n"
                + "第2章 二\n\n" + bodyChapter + "\n";
        var candidates = com.zzdzz.business.novel.service.parser.internal.candidate
                .ChapterBoundaryCandidateGenerator.INSTANCE.generate(fullText).stream()
                .filter(c -> c.getConfidence() > 0)
                .toList();
        assertEquals(2, candidates.size());

        // LLM 仅返回 1 条（移除了它认为的假阳性）
        String llmJson = "[{\"title\":\"第1章 一\",\"startOffset\":0,\"endOffset\":130}]";
        when(skillEngine.invoke(any(SkillRequest.class)))
                .thenReturn(SkillResponse.builder().content(llmJson).build());

        var boundaries = service.invokeChapterDetectWithCandidates(4L, fullText, candidates);

        assertEquals(1, boundaries.size(), "LLM 移除后剩 1 条");
        assertEquals("第1章 一", boundaries.get(0).title());
    }
}
