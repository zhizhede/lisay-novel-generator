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
import com.zzdzz.business.novel.service.parser.internal.StageExecutionResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import org.mockito.ArgumentMatchers;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * 全书大纲生成服务单元测试。
 */
@DisplayName("DefaultBookOutlineService 全书大纲")
class DefaultBookOutlineServiceTest {

    private NovelParseChapterMapper chapterMapper;
    private NovelParseCharacterMapper characterMapper;
    private NovelMaterialMapper materialMapper;
    private NovelParseJobMapper jobMapper;
    private SkillEngine skillEngine;
    private ParseEventPublisher eventPublisher;
    private NovelParseJobUpdater jobUpdater;
    private DefaultBookOutlineService service;

    @BeforeEach
    void setUp() {
        chapterMapper = mock(NovelParseChapterMapper.class);
        characterMapper = mock(NovelParseCharacterMapper.class);
        materialMapper = mock(NovelMaterialMapper.class);
        jobMapper = mock(NovelParseJobMapper.class);
        skillEngine = mock(SkillEngine.class);
        eventPublisher = mock(ParseEventPublisher.class);
        jobUpdater = mock(NovelParseJobUpdater.class);

        service = new DefaultBookOutlineService(
                jobMapper, eventPublisher, jobUpdater, chapterMapper, characterMapper,
                materialMapper, skillEngine);
        service.initialBackoffMs = 1L;
    }

    private NovelParseChapterDO mockChapter(int index, String title, String outline) {
        NovelParseChapterDO ch = new NovelParseChapterDO();
        ch.setId((long) index);
        ch.setJobId(100L);
        ch.setChapterIndex(index);
        ch.setChapterTitle(title);
        ch.setOutlineStatus((short) 2);
        ch.setOutlineContent(outline);
        return ch;
    }

    private NovelParseCharacterDO mockCharacter(long id, String name, String description) {
        NovelParseCharacterDO ch = new NovelParseCharacterDO();
        ch.setId(id);
        ch.setJobId(100L);
        ch.setCharacterName(name);
        ch.setDescription(description);
        return ch;
    }

    private NovelParseJobDO mockJob(long id, long projectId) {
        NovelParseJobDO job = new NovelParseJobDO();
        job.setId(id);
        job.setProjectId(projectId);
        return job;
    }

    @Test
    @DisplayName("doExecute：无章纲 → success + 不调 skill")
    void doExecuteNoOutline() {
        NovelParseJobDO job = mockJob(100L, 10L);
        when(chapterMapper.selectList(any())).thenReturn(List.of());

        StageExecutionResult result = service.doExecute(job);

        assertTrue(result.isSuccess());
        verifyNoInteractions(skillEngine);
    }

    @Test
    @DisplayName("doExecute：3 章 + 2 人物 → 1 次 skill 调用 + 写 material(BOOK_OUTLINE)")
    void doExecuteFullFlow() {
        NovelParseJobDO job = mockJob(100L, 10L);
        when(chapterMapper.selectList(any())).thenReturn(List.of(
                mockChapter(1, "ch1", "# 章纲1\n主角登场"),
                mockChapter(2, "ch2", "# 章纲2\n主角成长"),
                mockChapter(3, "ch3", "# 章纲3\n主角胜利")
        ));
        when(characterMapper.selectList(any())).thenReturn(List.of(
                mockCharacter(1L, "张三丰", "主角"),
                mockCharacter(2L, "李寻欢", "配角")
        ));
        when(skillEngine.invoke(any(SkillRequest.class))).thenReturn(
                SkillResponse.builder().success(true)
                        .content("# 全书大纲\nmainPlot: ...\ncoreConflict: ...")
                        .build()
        );
        when(materialMapper.<NovelMaterialDO>insert(any(NovelMaterialDO.class))).thenAnswer(inv -> {
            NovelMaterialDO m = inv.getArgument(0);
            m.setId(999L);
            return 1;
        });

        StageExecutionResult result = service.doExecute(job);

        assertTrue(result.isSuccess());
        // 验证：skill 调用 1 次
        verify(skillEngine, times(1)).invoke(any(SkillRequest.class));

        // 验证：materialMapper.insert 调用 1 次
        org.mockito.ArgumentCaptor<NovelMaterialDO> captor =
                org.mockito.ArgumentCaptor.forClass(NovelMaterialDO.class);
        verify(materialMapper, times(1)).<NovelMaterialDO>insert(captor.capture());
        NovelMaterialDO material = captor.getValue();
        assertEquals("BOOK_OUTLINE", material.getType());
        assertEquals(10L, material.getProjectId());
        assertEquals("NOVEL_PARSE", material.getSourceType());

        // 验证：userInput 包含章纲 + 人物
        org.mockito.ArgumentCaptor<SkillRequest> reqCaptor =
                org.mockito.ArgumentCaptor.forClass(SkillRequest.class);
        verify(skillEngine).invoke(reqCaptor.capture());
        SkillRequest req = reqCaptor.getValue();
        assertEquals(DefaultBookOutlineService.SKILL_CODE, req.getSkillCode());
        String userInput = req.getUserInput();
        assertTrue(userInput.contains("张三丰"), "userInput 应包含人物");
        assertTrue(userInput.contains("章纲1"), "userInput 应包含章纲");
    }

    @Test
    @DisplayName("doExecute：skill 返回空 → 3 次重试后 FAILED")
    void doExecuteSkillEmptyResponse() {
        NovelParseJobDO job = mockJob(100L, 10L);
        when(chapterMapper.selectList(any())).thenReturn(List.of(
                mockChapter(1, "ch1", "# 章纲1")
        ));
        when(characterMapper.selectList(any())).thenReturn(List.of());
        when(skillEngine.invoke(any(SkillRequest.class))).thenReturn(
                SkillResponse.builder().success(true).content("").build()
        );

        StageExecutionResult result = service.doExecute(job);

        assertFalse(result.isSuccess());
        verify(skillEngine, times(3)).invoke(any(SkillRequest.class));
        verify(materialMapper, never()).insert(ArgumentMatchers.<NovelMaterialDO>any());
    }

    @Test
    @DisplayName("doExecute：skill 抛异常 → 3 次重试 → FAILED")
    void doExecuteSkillException() {
        NovelParseJobDO job = mockJob(100L, 10L);
        when(chapterMapper.selectList(any())).thenReturn(List.of(
                mockChapter(1, "ch1", "# 章纲1")
        ));
        when(characterMapper.selectList(any())).thenReturn(List.of());
        when(skillEngine.invoke(any(SkillRequest.class))).thenThrow(
                new RuntimeException("timeout: skill always fail"));

        StageExecutionResult result = service.doExecute(job);

        assertFalse(result.isSuccess());
        assertEquals("NOVEL_PARSE_BOOK_OUTLINE_FAILED", result.getErrorCode());
        verify(skillEngine, times(3)).invoke(any(SkillRequest.class));
    }

    @Test
    @DisplayName("invokeSkill：chapterCount + characterCount 变量正确")
    void invokeSkillVars() {
        when(skillEngine.invoke(any(SkillRequest.class))).thenReturn(
                SkillResponse.builder().success(true).content("OK").build()
        );

        String result = service.invokeSkill(
                List.of(mockChapter(1, "ch1", "outline1"), mockChapter(2, "ch2", "outline2")),
                List.of(mockCharacter(1L, "name1", "desc1"))
        );

        assertEquals("OK", result);
        org.mockito.ArgumentCaptor<SkillRequest> captor =
                org.mockito.ArgumentCaptor.forClass(SkillRequest.class);
        verify(skillEngine).invoke(captor.capture());
        SkillRequest req = captor.getValue();
        assertEquals("2", req.getVars().get("chapterCount"));
        assertEquals("1", req.getVars().get("characterCount"));
    }
}