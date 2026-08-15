package com.zzdzz.business.novel.service.parser.impl;

import com.zzdzz.ai.skill.engine.SkillEngine;
import com.zzdzz.ai.skill.model.SkillRequest;
import com.zzdzz.ai.skill.model.SkillResponse;
import com.zzdzz.business.novel.persistence.entity.NovelMaterialDO;
import com.zzdzz.business.novel.persistence.entity.NovelParseChapterDO;
import com.zzdzz.business.novel.persistence.entity.NovelParseJobDO;
import com.zzdzz.business.novel.persistence.mapper.NovelMaterialMapper;
import com.zzdzz.business.novel.persistence.mapper.NovelParseChapterMapper;
import com.zzdzz.business.novel.persistence.mapper.NovelParseJobMapper;
import com.zzdzz.business.novel.service.parser.internal.ChapterOutlineContext;
import com.zzdzz.business.novel.service.parser.internal.NovelParseJobUpdater;
import com.zzdzz.business.novel.service.parser.internal.ParseEventPublisher;
import com.zzdzz.business.novel.service.parser.internal.ParseStage;
import com.zzdzz.business.novel.service.parser.internal.RagContextBuilder;
import com.zzdzz.business.novel.service.parser.internal.StageExecutionResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * 章纲生成服务单元测试。
 */
@DisplayName("DefaultChapterOutlineService 章纲生成")
class DefaultChapterOutlineServiceTest {

    private NovelParseChapterMapper chapterMapper;
    private NovelMaterialMapper materialMapper;
    private NovelParseJobMapper jobMapper;
    private SkillEngine skillEngine;
    private RagContextBuilder ragContextBuilder;
    private ParseEventPublisher eventPublisher;
    private NovelParseJobUpdater jobUpdater;
    private DefaultChapterOutlineService service;

    @BeforeEach
    void setUp() {
        chapterMapper = mock(NovelParseChapterMapper.class);
        materialMapper = mock(NovelMaterialMapper.class);
        jobMapper = mock(NovelParseJobMapper.class);
        skillEngine = mock(SkillEngine.class);
        ragContextBuilder = mock(RagContextBuilder.class);
        eventPublisher = mock(ParseEventPublisher.class);
        jobUpdater = mock(NovelParseJobUpdater.class);

        // mock RagContextBuilder.build 返回简单 context
        when(ragContextBuilder.build(any(NovelParseChapterDO.class))).thenAnswer(inv -> {
            NovelParseChapterDO ch = inv.getArgument(0);
            return new ChapterOutlineContext(ch, List.of(), ch.getCharCount() == null ? 0 : ch.getCharCount(), false, ch.getChapterContent(), null);
        });

        // markChapterSuccess / markChapterFailed 内部 selectById 拿最新 version。
        // 业务上正确，但 mock 不 setup 时返回 null，导致 updateById 静默不执行 — 业务功能没问题，但测试断言挂。
        // 默认 echo mock：selectById(id) → 返回 id 相同的 DO。具体的 chapter 状态由测试自己覆盖。
        when(chapterMapper.selectById(anyLong())).thenAnswer(inv -> {
            Long id = inv.getArgument(0);
            return mockChapter(id, id.intValue(), "", "", (short) 0);
        });

        service = new DefaultChapterOutlineService(
                jobMapper, eventPublisher, jobUpdater, chapterMapper, materialMapper,
                skillEngine, ragContextBuilder);
        // 测试用 1ms 退避，避免 BackoffRetry 默认 1000ms 拖慢测试
        service.initialBackoffMs = 1L;
    }

    /** 构造 mock 章节。 */
    private NovelParseChapterDO mockChapter(long id, int index, String title, String content, Short outlineStatus) {
        NovelParseChapterDO ch = new NovelParseChapterDO();
        ch.setId(id);
        ch.setJobId(100L);
        ch.setChapterIndex(index);
        ch.setChapterTitle(title);
        ch.setChapterContent(content);
        ch.setCharCount(content == null ? 0 : content.length());
        ch.setOutlineStatus(outlineStatus);
        return ch;
    }

    private NovelParseJobDO mockJob(long id, long projectId) {
        NovelParseJobDO job = new NovelParseJobDO();
        job.setId(id);
        job.setProjectId(projectId);
        return job;
    }

    @Test
    @DisplayName("execute：无待处理章节 → success + 不调 LLM")
    void executeNoChapter() {
        NovelParseJobDO job = mockJob(100L, 10L);
        when(chapterMapper.selectList(any())).thenReturn(List.of());

        StageExecutionResult result = service.doExecute(job);

        assertTrue(result.isSuccess());
        verifyNoInteractions(skillEngine);
        verifyNoInteractions(materialMapper);
    }

    @Test
    @DisplayName("execute：单章成功 → material 写入 + chapter.outlineId 关联")
    void executeSingleChapterSuccess() {
        NovelParseJobDO job = mockJob(100L, 10L);
        NovelParseChapterDO ch1 = mockChapter(1L, 1, "第一章 测试", "凡人张三丰在武当山学艺十六年... 终于练成绝世神功，准备下山闯荡江湖。", (short) 0);
        when(chapterMapper.selectList(any())).thenReturn(List.of(ch1));

        // mock Skill 返回
        when(skillEngine.invoke(any(SkillRequest.class))).thenReturn(
                SkillResponse.builder().success(true).content("# 第一章章纲\n本章主角张三丰在武当山学艺...").build()
        );
        // mock materialMapper.insert 后回填 ID
        when(materialMapper.insert(any(NovelMaterialDO.class))).thenAnswer(inv -> {
            NovelMaterialDO m = inv.getArgument(0);
            m.setId(999L);
            return 1;
        });

        StageExecutionResult result = service.doExecute(job);

        assertTrue(result.isSuccess());

        // 验证：skill 被调 1 次
        verify(skillEngine, times(1)).invoke(any(SkillRequest.class));

        // 验证：materialMapper.insert 被调 1 次
        ArgumentCaptor<NovelMaterialDO> materialCaptor = ArgumentCaptor.forClass(NovelMaterialDO.class);
        verify(materialMapper, times(1)).insert(materialCaptor.capture());
        NovelMaterialDO material = materialCaptor.getValue();
        assertEquals("CHAPTER_OUTLINE", material.getType());
        assertEquals(10L, material.getProjectId());
        assertEquals("NOVEL_PARSE", material.getSourceType());

        // 验证：chapterMapper.updateById 被调 1 次（outline_status=2 + outlineId=999）
        ArgumentCaptor<NovelParseChapterDO> chapterCaptor = ArgumentCaptor.forClass(NovelParseChapterDO.class);
        verify(chapterMapper, atLeastOnce()).updateById(chapterCaptor.capture());
        NovelParseChapterDO update = chapterCaptor.getValue();
        assertEquals((short) 2, update.getOutlineStatus());
        assertEquals(999L, update.getOutlineId());
        assertNotNull(update.getOutlineContent());

        // 验证：CHAPTER_DONE 事件
        verify(eventPublisher).publishChapterDone(eq(100L), eq(ParseStage.CHAPTER_OUTLINE), eq(1L), eq(1), eq("SUCCESS"));
    }

    @Test
    @DisplayName("execute：单章 LLM 失败 3 次 → outline_status=3 + outline_error")
    void executeSingleChapterFailAfter3Attempts() {
        NovelParseJobDO job = mockJob(100L, 10L);
        NovelParseChapterDO ch1 = mockChapter(1L, 1, "第一章", "凡人张三丰在武当山学艺十六年... 终于练成绝世神功，准备下山闯荡江湖。", (short) 0);
        when(chapterMapper.selectList(any())).thenReturn(List.of(ch1));

        // skill 始终失败
        when(skillEngine.invoke(any(SkillRequest.class))).thenThrow(new RuntimeException("timeout: always fail"));

        StageExecutionResult result = service.doExecute(job);

        assertTrue(result.isSuccess(), "partial success: 任务仍视为成功（进入下一阶段）");
        verify(skillEngine, times(3)).invoke(any(SkillRequest.class));

        // chapter outline_status=3 + outline_error
        ArgumentCaptor<NovelParseChapterDO> chapterCaptor = ArgumentCaptor.forClass(NovelParseChapterDO.class);
        verify(chapterMapper, atLeastOnce()).updateById(chapterCaptor.capture());
        NovelParseChapterDO update = chapterCaptor.getValue();
        assertEquals((short) 3, update.getOutlineStatus());
        assertNotNull(update.getOutlineError());

        // CHAPTER_DONE 事件 FAILED
        verify(eventPublisher).publishChapterDone(eq(100L), eq(ParseStage.CHAPTER_OUTLINE), eq(1L), eq(1), eq("FAILED"));
    }

    @Test
    @DisplayName("execute：第 1 次失败 + 第 2 次成功 → 重试有效")
    void executeRetryThenSuccess() {
        NovelParseJobDO job = mockJob(100L, 10L);
        NovelParseChapterDO ch1 = mockChapter(1L, 1, "第一章", "凡人张三丰在武当山学艺十六年... 终于练成绝世神功，准备下山闯荡江湖。", (short) 0);
        when(chapterMapper.selectList(any())).thenReturn(List.of(ch1));

        AtomicInteger callCount = new AtomicInteger(0);
        when(skillEngine.invoke(any(SkillRequest.class))).thenAnswer(inv -> {
            if (callCount.incrementAndGet() == 1) {
                throw new RuntimeException("timeout: first attempt failed");
            }
            return SkillResponse.builder().success(true).content("# 第一章章纲").build();
        });
        when(materialMapper.insert(any(NovelMaterialDO.class))).thenAnswer(inv -> {
            NovelMaterialDO m = inv.getArgument(0);
            m.setId(999L);
            return 1;
        });

        StageExecutionResult result = service.doExecute(job);

        assertTrue(result.isSuccess());
        verify(skillEngine, times(2)).invoke(any(SkillRequest.class));
    }

    @Test
    @DisplayName("execute：Skill 返回空 → outline_status=3")
    void executeEmptySkillResponse() {
        NovelParseJobDO job = mockJob(100L, 10L);
        NovelParseChapterDO ch1 = mockChapter(1L, 1, "第一章", "凡人张三丰在武当山学艺十六年... 终于练成绝世神功，准备下山闯荡江湖。", (short) 0);
        when(chapterMapper.selectList(any())).thenReturn(List.of(ch1));

        when(skillEngine.invoke(any(SkillRequest.class))).thenReturn(
                SkillResponse.builder().success(true).content("").build()   // 空 content
        );

        StageExecutionResult result = service.doExecute(job);

        assertTrue(result.isSuccess());
        verify(skillEngine, times(3)).invoke(any(SkillRequest.class));

        ArgumentCaptor<NovelParseChapterDO> chapterCaptor = ArgumentCaptor.forClass(NovelParseChapterDO.class);
        verify(chapterMapper, atLeastOnce()).updateById(chapterCaptor.capture());
        NovelParseChapterDO update = chapterCaptor.getValue();
        assertEquals((short) 3, update.getOutlineStatus());
    }

    @Test
    @DisplayName("execute：3 章混合（成功/失败/成功）→ 任务 success + partial success 计数")
    void executeMixedChapters() {
        NovelParseJobDO job = mockJob(100L, 10L);
        NovelParseChapterDO ch1 = mockChapter(1L, 1, "ch1", "凡人张三丰在武当山学艺十六年... 终于练成绝世神功，准备下山闯荡江湖。", (short) 0);
        NovelParseChapterDO ch2 = mockChapter(2L, 2, "ch2", "凡人张三丰在武当山学艺十六年... 终于练成绝世神功，准备下山闯荡江湖。", (short) 0);
        NovelParseChapterDO ch3 = mockChapter(3L, 3, "ch3", "凡人张三丰在武当山学艺十六年... 终于练成绝世神功，准备下山闯荡江湖。", (short) 0);
        when(chapterMapper.selectList(any())).thenReturn(List.of(ch1, ch2, ch3));

        // ch1 成功，ch2 失败 3 次，ch3 成功
        when(skillEngine.invoke(any(SkillRequest.class))).thenAnswer(inv -> {
            SkillRequest req = inv.getArgument(0);
            String title = req.getVars().get("chapterTitle");
            if ("ch2".equals(title)) {
                throw new RuntimeException("timeout: chapter 2 always fail");
            }
            return SkillResponse.builder().success(true).content("# 章纲 " + title).build();
        });
        when(materialMapper.insert(any(NovelMaterialDO.class))).thenAnswer(inv -> {
            NovelMaterialDO m = inv.getArgument(0);
            m.setId(System.nanoTime());
            return 1;
        });

        StageExecutionResult result = service.doExecute(job);

        assertTrue(result.isSuccess(), "混合结果视为 success（partial success）");
        verify(skillEngine, times(5)).invoke(any(SkillRequest.class));  // 1 + 3 + 1

        // 验证 CHAPTER_DONE 事件：2 SUCCESS + 1 FAILED
        verify(eventPublisher, times(2)).publishChapterDone(eq(100L), eq(ParseStage.CHAPTER_OUTLINE), anyLong(), anyInt(), eq("SUCCESS"));
        verify(eventPublisher, times(1)).publishChapterDone(eq(100L), eq(ParseStage.CHAPTER_OUTLINE), anyLong(), anyInt(), eq("FAILED"));
    }

    @Test
    @DisplayName("execute：进度事件触发（含 chapter_count + total）")
    void executeProgressEvent() {
        NovelParseJobDO job = mockJob(100L, 10L);
        List<NovelParseChapterDO> chapters = new ArrayList<>();
        for (int i = 1; i <= 3; i++) {
            chapters.add(mockChapter((long) i, i, "ch" + i, "凡人张三丰在武当山学艺十六年... 终于练成绝世神功，准备下山闯荡江湖。", (short) 0));
        }
        when(chapterMapper.selectList(any())).thenReturn(chapters);
        when(skillEngine.invoke(any(SkillRequest.class))).thenReturn(
                SkillResponse.builder().success(true).content("章纲").build()
        );
        when(materialMapper.insert(any(NovelMaterialDO.class))).thenAnswer(inv -> {
            NovelMaterialDO m = inv.getArgument(0);
            m.setId(System.nanoTime());
            return 1;
        });

        service.doExecute(job);

        // 进度事件：每章处理后发 1 次，共 3 次
        verify(eventPublisher, times(3)).publishStageProgress(eq(100L), eq(ParseStage.CHAPTER_OUTLINE), anyInt(), eq(3), anyString());
    }

    @Test
    @DisplayName("isRetryable：timeout / 429 / 503 / connection → true")
    void isRetryableMatching() {
        DefaultChapterOutlineService service = this.service;
        assertTrue(service.isRetryable(new RuntimeException("timeout, please retry")));
        assertTrue(service.isRetryable(new RuntimeException("rate limit exceeded")));
        assertTrue(service.isRetryable(new RuntimeException("HTTP 429")));
        assertTrue(service.isRetryable(new RuntimeException("Service unavailable 503")));
        assertTrue(service.isRetryable(new RuntimeException("Connection refused")));
        assertTrue(service.isRetryable(new RuntimeException("service temporarily unavailable")));
    }

    @Test
    @DisplayName("isRetryable：参数错误 / 内容审核 → false")
    void isRetryableNonMatching() {
        assertFalse(service.isRetryable(new RuntimeException("参数错误：prompt 格式非法")));
        assertFalse(service.isRetryable(new RuntimeException("内容审核拒绝：违反政策")));
        assertFalse(service.isRetryable(new RuntimeException("permission denied")));
    }
}