package com.zzdzz.business.novel.service.parser.impl;

import com.zzdzz.ai.skill.engine.SkillEngine;
import com.zzdzz.ai.skill.model.SkillRequest;
import com.zzdzz.ai.skill.model.SkillResponse;
import com.zzdzz.business.novel.persistence.entity.NovelMaterialDO;
import com.zzdzz.business.novel.persistence.entity.NovelParseCharacterDO;
import com.zzdzz.business.novel.persistence.entity.NovelParseChapterDO;
import com.zzdzz.business.novel.persistence.entity.NovelParseJobDO;
import com.zzdzz.business.novel.persistence.mapper.NovelMaterialMapper;
import com.zzdzz.business.novel.persistence.mapper.NovelParseChapterMapper;
import com.zzdzz.business.novel.persistence.mapper.NovelParseCharacterMapper;
import com.zzdzz.business.novel.persistence.mapper.NovelParseJobMapper;
import com.zzdzz.business.novel.service.parser.internal.NovelParseJobUpdater;
import com.zzdzz.business.novel.service.parser.internal.ParseEventPublisher;
import com.zzdzz.business.novel.service.parser.internal.ParseStage;
import com.zzdzz.business.novel.service.parser.internal.RagContextBuilder;
import com.zzdzz.business.novel.service.parser.internal.StageExecutionResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.*;

/**
 * 人物抽取服务单元测试。
 */
@DisplayName("DefaultCharacterExtractService 人物抽取")
class DefaultCharacterExtractServiceTest {

    private NovelParseChapterMapper chapterMapper;
    private NovelParseCharacterMapper characterMapper;
    private NovelMaterialMapper materialMapper;
    private NovelParseJobMapper jobMapper;
    private SkillEngine skillEngine;
    private RagContextBuilder ragContextBuilder;
    private ParseEventPublisher eventPublisher;
    private NovelParseJobUpdater jobUpdater;
    private DefaultCharacterExtractService service;

    @BeforeEach
    void setUp() {
        chapterMapper = mock(NovelParseChapterMapper.class);
        characterMapper = mock(NovelParseCharacterMapper.class);
        materialMapper = mock(NovelMaterialMapper.class);
        jobMapper = mock(NovelParseJobMapper.class);
        skillEngine = mock(SkillEngine.class);
        ragContextBuilder = mock(RagContextBuilder.class);
        eventPublisher = mock(ParseEventPublisher.class);
        jobUpdater = mock(NovelParseJobUpdater.class);

        service = new DefaultCharacterExtractService(
                jobMapper, eventPublisher, jobUpdater, chapterMapper, characterMapper,
                materialMapper, skillEngine, ragContextBuilder);
        service.initialBackoffMs = 1L;
    }

    private NovelParseChapterDO mockChapter(long id, int index, String title, String content) {
        NovelParseChapterDO ch = new NovelParseChapterDO();
        ch.setId(id);
        ch.setJobId(100L);
        ch.setChapterIndex(index);
        ch.setChapterTitle(title);
        ch.setChapterContent(content);
        ch.setCharCount(content == null ? 0 : content.length());
        ch.setOutlineStatus((short) 0);
        return ch;
    }

    private NovelParseJobDO mockJob(long id, long projectId) {
        NovelParseJobDO job = new NovelParseJobDO();
        job.setId(id);
        job.setProjectId(projectId);
        return job;
    }

    @Test
    @DisplayName("doExecute：无章节 → success + 不调 skill")
    void doExecuteNoChapter() {
        NovelParseJobDO job = mockJob(100L, 10L);
        when(chapterMapper.selectList(any())).thenReturn(List.of());

        StageExecutionResult result = service.doExecute(job);

        assertTrue(result.isSuccess());
        verifyNoInteractions(skillEngine);
    }

    @Test
    @DisplayName("doExecute：3 章逐章抽取 + 1 次聚合 + 写 material/character")
    void doExecuteFullFlow() {
        NovelParseJobDO job = mockJob(100L, 10L);
        List<NovelParseChapterDO> chapters = List.of(
                mockChapter(1L, 1, "ch1", "凡人张三丰登场"),
                mockChapter(2L, 2, "ch2", "李寻欢出现"),
                mockChapter(3L, 3, "ch3", "张三丰与李寻欢大战")
        );
        when(chapterMapper.selectList(any())).thenReturn(chapters);

        // mock skill：
        //   前 3 次调用（per chapter）→ "张三丰|主角"
        //   第 4 次调用（aggregate）→ 聚合结果
        List<String> perChapterResponse = List.of(
                "张三丰|主角|1",
                "李寻欢|配角|2",
                "张三丰|主角|3"   // 重复出现
        );
        String aggregateResponse = "# 聚合结果\n张三丰|张三|主角|主角设定\n李寻欢|李|配角|配角设定";
        when(skillEngine.invoke(any(SkillRequest.class))).thenAnswer(inv -> {
            SkillRequest req = inv.getArgument(0);
            if (DefaultCharacterExtractService.SKILL_CODE_AGGREGATE.equals(req.getSkillCode())) {
                return SkillResponse.builder().success(true).content(aggregateResponse).build();
            }
            // 逐章
            int idx = Integer.parseInt(req.getVars().get("chapterIndex")) - 1;
            return SkillResponse.builder().success(true).content(perChapterResponse.get(idx)).build();
        });
        when(materialMapper.insert(any(NovelMaterialDO.class))).thenAnswer(inv -> {
            NovelMaterialDO m = inv.getArgument(0);
            m.setId(System.nanoTime());
            return 1;
        });

        StageExecutionResult result = service.doExecute(job);

        assertTrue(result.isSuccess());
        // 验证：4 次 skill 调用（3 per-chapter + 1 aggregate）
        verify(skillEngine, times(4)).invoke(any(SkillRequest.class));

        // 验证：materialMapper.insert 调用 2 次（2 个人物）
        verify(materialMapper, times(2)).insert(any(NovelMaterialDO.class));

        // 验证：characterMapper.insert 调用 2 次
        verify(characterMapper, times(2)).insert(any(NovelParseCharacterDO.class));

        // 验证：进度事件（每章一次 + 最后一次）
        verify(eventPublisher, atLeastOnce()).publishStageProgress(
                eq(100L), eq(ParseStage.CHARACTER_EXTRACT), anyInt(), eq(3), anyString());
    }

    @Test
    @DisplayName("doExecute：所有章节 skill 失败 → 全任务 FAILED")
    void doExecuteAllChapterFailed() {
        NovelParseJobDO job = mockJob(100L, 10L);
        List<NovelParseChapterDO> chapters = List.of(
                mockChapter(1L, 1, "ch1", "content1"),
                mockChapter(2L, 2, "ch2", "content2")
        );
        when(chapterMapper.selectList(any())).thenReturn(chapters);
        when(skillEngine.invoke(any(SkillRequest.class))).thenThrow(
                new RuntimeException("timeout: per-chapter failed"));

        StageExecutionResult result = service.doExecute(job);

        assertFalse(result.isSuccess());
        assertEquals("NOVEL_PARSE_CHARACTER_EXTRACT_FAILED", result.getErrorCode());
    }

    @Test
    @DisplayName("doExecute：部分章节失败 + 聚合成功 → task success（partial success 走聚合）")
    void doExecutePartialChapterFailedButAggregateSuccess() {
        NovelParseJobDO job = mockJob(100L, 10L);
        List<NovelParseChapterDO> chapters = List.of(
                mockChapter(1L, 1, "ch1", "content1"),
                mockChapter(2L, 2, "ch2", "content2")
        );
        when(chapterMapper.selectList(any())).thenReturn(chapters);

        // per-chapter 第一次调用抛异常（走 retry 3 次后失败），第二次成功
        // 这里用 List.of 模拟"ch1 失败 → 空 raw"，ch2 成功
        when(skillEngine.invoke(any(SkillRequest.class))).thenAnswer(inv -> {
            SkillRequest req = inv.getArgument(0);
            if (DefaultCharacterExtractService.SKILL_CODE_AGGREGATE.equals(req.getSkillCode())) {
                return SkillResponse.builder().success(true).content("# 聚合\n张三丰|主角|设定").build();
            }
            int idx = Integer.parseInt(req.getVars().get("chapterIndex")) - 1;
            if (idx == 0) {
                throw new RuntimeException("timeout: ch1 always fail");
            }
            return SkillResponse.builder().success(true).content("李寻欢|配角").build();
        });
        when(materialMapper.insert(any(NovelMaterialDO.class))).thenAnswer(inv -> {
            NovelMaterialDO m = inv.getArgument(0);
            m.setId(System.nanoTime());
            return 1;
        });

        StageExecutionResult result = service.doExecute(job);

        assertTrue(result.isSuccess(), "ch1 失败但聚合仍能进行，视为成功");
        verify(materialMapper, atLeastOnce()).insert(any(NovelMaterialDO.class));
    }

    @Test
    @DisplayName("doExecute：聚合失败 → task FAILED")
    void doExecuteAggregateFailed() {
        NovelParseJobDO job = mockJob(100L, 10L);
        when(chapterMapper.selectList(any())).thenReturn(List.of(
                mockChapter(1L, 1, "ch1", "content1")
        ));

        // per-chapter 成功，aggregate 失败
        when(skillEngine.invoke(any(SkillRequest.class))).thenAnswer(inv -> {
            SkillRequest req = inv.getArgument(0);
            if (DefaultCharacterExtractService.SKILL_CODE_AGGREGATE.equals(req.getSkillCode())) {
                throw new RuntimeException("timeout: aggregate failed");
            }
            return SkillResponse.builder().success(true).content("张三丰|主角").build();
        });

        StageExecutionResult result = service.doExecute(job);

        assertFalse(result.isSuccess());
        assertEquals("NOVEL_PARSE_CHARACTER_AGGREGATE_FAILED", result.getErrorCode());
    }

    @Test
    @DisplayName("parseCharacterList：跳过空行 + # 注释")
    void parseCharacterList() {
        String raw = "# 标题\n\n张三丰|主角\n\n# 注释\n李寻欢|配角\n";
        List<String> result = service.parseCharacterList(raw);
        assertEquals(2, result.size());
        assertEquals("张三丰|主角", result.get(0));
        assertEquals("李寻欢|配角", result.get(1));
    }

    @Test
    @DisplayName("parseCharacterList：null 输入 → 空列表")
    void parseCharacterListNull() {
        List<String> result = service.parseCharacterList(null);
        assertNotNull(result);
        assertTrue(result.isEmpty());
    }
}