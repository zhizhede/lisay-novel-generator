package com.zzdzz.business.novel.service.parser.impl;

import com.zzdzz.business.novel.persistence.entity.NovelParseChapterDO;
import com.zzdzz.business.novel.persistence.entity.NovelParseJobDO;
import com.zzdzz.business.novel.persistence.mapper.NovelParseChapterMapper;
import com.zzdzz.business.novel.persistence.mapper.NovelParseJobMapper;
import com.zzdzz.business.novel.service.parser.internal.ChapterInstruction;
import com.zzdzz.business.novel.service.parser.internal.ChapterInstructionType;
import com.zzdzz.business.novel.service.parser.internal.NovelParseOrchestrator;
import com.zzdzz.business.novel.service.parser.internal.ParseEventPublisher;
import com.zzdzz.business.novel.service.parser.internal.ParseStage;
import com.zzdzz.business.novel.service.parser.internal.ReviewDeadlineManager;
import com.zzdzz.business.novel.service.parser.internal.StageExecutionResult;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ScheduledFuture;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * 章节审核服务单元测试。
 */
@DisplayName("DefaultChapterReviewService 审核")
class DefaultChapterReviewServiceTest {

    

    private NovelParseJobMapper jobMapper;
    private NovelParseChapterMapper chapterMapper;
    private ParseEventPublisher eventPublisher;
    private ReviewDeadlineManager deadlineManager;
    private NovelParseOrchestrator orchestrator;
    private DefaultChapterReviewService service;

    @BeforeEach
    void setUp() {
        jobMapper = mock(NovelParseJobMapper.class);
        chapterMapper = mock(NovelParseChapterMapper.class);
        eventPublisher = mock(ParseEventPublisher.class);
        deadlineManager = mock(ReviewDeadlineManager.class);
        orchestrator = mock(NovelParseOrchestrator.class);

        service = new DefaultChapterReviewService(
                jobMapper, chapterMapper, eventPublisher, deadlineManager, orchestrator);

        // mock job
        NovelParseJobDO job = new NovelParseJobDO();
        job.setId(100L);
        when(jobMapper.selectById(100L)).thenReturn(job);

        // mock deadlineManager.startReview 返回真实 ReviewDeadline（避免 NPE）
        com.zzdzz.business.novel.service.parser.internal.ReviewDeadline rd =
                com.zzdzz.business.novel.service.parser.internal.ReviewDeadline.builder()
                        .jobId(100L)
                        .deadline(OffsetDateTime.now().plusSeconds(30))
                        .initialSeconds(30)
                        .future(mock(ScheduledFuture.class))
                        .paused(false)
                        .build();
        when(deadlineManager.startReview(eq(100L), anyInt(), any())).thenReturn(rd);
    }

    private NovelParseChapterDO mockChapter(long id, int index, String title, String content) {
        NovelParseChapterDO ch = new NovelParseChapterDO();
        ch.setId(id);
        ch.setJobId(100L);
        ch.setChapterIndex(index);
        ch.setChapterTitle(title);
        ch.setChapterContent(content);
        ch.setCharCount(content == null ? 0 : content.length());
        ch.setReviewStatus((short) 0);
        return ch;
    }

    @Test
    @DisplayName("startReview：启动 30s 倒计时 + 推送 REVIEW_WAIT 事件")
    void startReview() {
        String deadlineStr = service.startReview(100L, 30);

        assertNotNull(deadlineStr);
        verify(deadlineManager).startReview(eq(100L), eq(30), any());
        verify(eventPublisher).publishReviewWait(eq(100L), any(), any());
        // job stage 更新为 REVIEW_WAITING
        ArgumentCaptor<NovelParseJobDO> jobCaptor = ArgumentCaptor.forClass(NovelParseJobDO.class);
        verify(jobMapper).updateById(jobCaptor.capture());
        assertEquals("REVIEW_WAITING", jobCaptor.getValue().getStage());
    }

    @Test
    @DisplayName("submitInstruction APPROVE 空列表 → 标记所有章节 + 续期倒计时")
    void submitApproveAll() {
        ChapterInstruction instruction = ChapterInstruction.builder()
                .type(ChapterInstructionType.APPROVE)
                .chapterIds(List.of())
                .build();

        String result = service.submitInstruction(100L, instruction);

        assertTrue(result.contains("所有章节"));
        verify(chapterMapper).update(any(), any());  // 至少一次 update
        verify(deadlineManager, atLeastOnce()).startReview(eq(100L), eq(30), any());
        verify(eventPublisher).publishReviewAction(eq(100L), eq("APPROVE"), any());
    }

    @Test
    @DisplayName("submitInstruction APPROVE 指定章节 → 仅更新指定章节")
    void submitApproveSpecific() {
        ChapterInstruction instruction = ChapterInstruction.builder()
                .type(ChapterInstructionType.APPROVE)
                .chapterIds(Arrays.asList(1L, 2L, 3L))
                .build();

        String result = service.submitInstruction(100L, instruction);

        assertTrue(result.contains("3"));
        verify(chapterMapper).update(any(), any());
    }

    @Test
    @DisplayName("submitInstruction MERGE：合并 3 章为 1 章 + 软删除其他")
    void submitMerge() {
        ChapterInstruction instruction = ChapterInstruction.builder()
                .type(ChapterInstructionType.MERGE)
                .chapterIds(Arrays.asList(1L, 2L, 3L))
                .newTitle("合并后的章节")
                .build();

        when(chapterMapper.selectBatchIds(any())).thenReturn(List.of(
                mockChapter(1L, 1, "ch1", "content1"),
                mockChapter(2L, 2, "ch2", "content2"),
                mockChapter(3L, 3, "ch3", "content3")
        ));

        String result = service.submitInstruction(100L, instruction);

        assertTrue(result.contains("合并"));
        assertTrue(result.contains("3"));
        // 验证：首章 update（title + content）+ 软删除其他章节（update(null, wrapper)）
        verify(chapterMapper).updateById(any(NovelParseChapterDO.class));  // 首章 update
        verify(chapterMapper).update(any(), any());                       // 软删除其他章节
    }

    @Test
    @DisplayName("submitInstruction MERGE 少于 2 章 → 抛异常")
    void submitMergeTooFew() {
        ChapterInstruction instruction = ChapterInstruction.builder()
                .type(ChapterInstructionType.MERGE)
                .chapterIds(List.of(1L))
                .newTitle("test")
                .build();

        assertThrows(RuntimeException.class, () -> service.submitInstruction(100L, instruction));
    }

    @Test
    @DisplayName("submitInstruction SPLIT：按 splitPoint 拆分为两章")
    void submitSplit() {
        ChapterInstruction instruction = ChapterInstruction.builder()
                .type(ChapterInstructionType.SPLIT)
                .chapterIds(List.of(1L))
                .splitPoint("中点")
                .newTitle("后半章")
                .build();

        when(chapterMapper.selectById(1L)).thenReturn(
                mockChapter(1L, 1, "ch1", "前半内容中点后半内容"));

        String result = service.submitInstruction(100L, instruction);

        assertTrue(result.contains("拆分"));
        verify(chapterMapper).updateById(any(NovelParseChapterDO.class));  // 更新原章节
        verify(chapterMapper).<NovelParseChapterDO>insert(any(NovelParseChapterDO.class));    // 插入新章节
    }

    @Test
    @DisplayName("submitInstruction SPLIT：splitPoint 不在正文中 → 抛异常")
    void submitSplitNotFound() {
        ChapterInstruction instruction = ChapterInstruction.builder()
                .type(ChapterInstructionType.SPLIT)
                .chapterIds(List.of(1L))
                .splitPoint("不存在的字符串")
                .build();

        when(chapterMapper.selectById(1L)).thenReturn(
                mockChapter(1L, 1, "ch1", "content"));

        assertThrows(RuntimeException.class, () -> service.submitInstruction(100L, instruction));
    }

    @Test
    @DisplayName("submitInstruction RENAME：更新章节标题")
    void submitRename() {
        ChapterInstruction instruction = ChapterInstruction.builder()
                .type(ChapterInstructionType.RENAME)
                .chapterIds(List.of(1L))
                .newTitle("新标题")
                .build();

        String result = service.submitInstruction(100L, instruction);

        assertTrue(result.contains("新标题"));
        ArgumentCaptor<NovelParseChapterDO> captor = ArgumentCaptor.forClass(NovelParseChapterDO.class);
        verify(chapterMapper).updateById(captor.capture());
        assertEquals("新标题", captor.getValue().getChapterTitle());
    }

    @Test
    @DisplayName("submitInstruction RENAME newTitle 为空 → 抛异常")
    void submitRenameEmptyTitle() {
        ChapterInstruction instruction = ChapterInstruction.builder()
                .type(ChapterInstructionType.RENAME)
                .chapterIds(List.of(1L))
                .newTitle("")
                .build();

        assertThrows(RuntimeException.class, () -> service.submitInstruction(100L, instruction));
    }

    @Test
    @DisplayName("submitInstruction DELETE：软删除章节")
    void submitDelete() {
        ChapterInstruction instruction = ChapterInstruction.builder()
                .type(ChapterInstructionType.DELETE)
                .chapterIds(Arrays.asList(1L, 2L))
                .build();

        String result = service.submitInstruction(100L, instruction);

        assertTrue(result.contains("删除"));
        verify(chapterMapper).update(any(), any());  // 软删除走 wrapper
    }

    @Test
    @DisplayName("confirm：取消倒计时 + 推下一阶段")
    void confirm() {
        StageExecutionResult result = service.confirm(100L);

        assertTrue(result.isSuccess());
        verify(deadlineManager).cancelReview(100L);
        verify(orchestrator).runPipeline(100L);
    }

    @Test
    @DisplayName("cancel：取消倒计时")
    void cancel() {
        service.cancel(100L);
        verify(deadlineManager).cancelReview(100L);
    }

    @Test
    @DisplayName("ChapterInstructionType.fromString：大小写不敏感")
    void fromString() {
        assertEquals(ChapterInstructionType.APPROVE, ChapterInstructionType.fromString("approve"));
        assertEquals(ChapterInstructionType.MERGE, ChapterInstructionType.fromString("MERGE"));
        assertEquals(ChapterInstructionType.RENAME, ChapterInstructionType.fromString("Rename"));
        assertNull(ChapterInstructionType.fromString(null));
    }

    @Test
    @DisplayName("listChapters：返回章节 DO 列表")
    void listChapters() {
        when(chapterMapper.selectList(any())).thenReturn(List.of(
                mockChapter(1L, 1, "ch1", "content1"),
                mockChapter(2L, 2, "ch2", "content2")
        ));
        List<?> result = service.listChapters(100L);
        assertEquals(2, result.size());
    }
}