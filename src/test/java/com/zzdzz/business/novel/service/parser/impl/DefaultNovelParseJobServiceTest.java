package com.zzdzz.business.novel.service.parser.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.zzdzz.business.novel.api.dto.ParseJobDetailDTO;
import com.zzdzz.business.novel.api.form.ParseStartForm;
import com.zzdzz.business.novel.persistence.entity.NovelParseCharacterDO;
import com.zzdzz.business.novel.persistence.entity.NovelParseChapterDO;
import com.zzdzz.business.novel.persistence.entity.NovelParseJobDO;
import com.zzdzz.business.novel.persistence.mapper.NovelParseCharacterMapper;
import com.zzdzz.business.novel.persistence.mapper.NovelParseChapterMapper;
import com.zzdzz.business.novel.persistence.mapper.NovelParseJobMapper;
import com.zzdzz.business.novel.service.parser.internal.NovelParseOrchestrator;
import com.zzdzz.business.novel.service.parser.internal.ParseEventPublisher;
import com.zzdzz.common.context.UserContext;
import com.zzdzz.common.exception.BizException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.*;

/**
 * 默认解析任务服务单元测试。
 */
@DisplayName("DefaultNovelParseJobService 任务服务")
class DefaultNovelParseJobServiceTest {

    private NovelParseJobMapper jobMapper;
    private NovelParseChapterMapper chapterMapper;
    private NovelParseCharacterMapper characterMapper;
    private NovelParseOrchestrator orchestrator;
    private ParseEventPublisher eventPublisher;
    private DefaultNovelParseJobService service;

    @BeforeEach
    void setUp() {
        jobMapper = mock(NovelParseJobMapper.class);
        chapterMapper = mock(NovelParseChapterMapper.class);
        characterMapper = mock(NovelParseCharacterMapper.class);
        orchestrator = mock(NovelParseOrchestrator.class);
        eventPublisher = mock(ParseEventPublisher.class);

        service = new DefaultNovelParseJobService(
                jobMapper, chapterMapper, characterMapper,
                orchestrator, eventPublisher);

        // 模拟当前用户 id=10（client 类型）
        UserContext.set(10L, "testuser", UserContext.TYPE_CLIENT, java.util.List.of("CLIENT_USER"));

        // mock jobMapper.insert 后回填 ID
        when(jobMapper.insert(any(NovelParseJobDO.class))).thenAnswer(inv -> {
            NovelParseJobDO j = inv.getArgument(0);
            j.setId(System.nanoTime());
            return 1;
        });
    }

    @AfterEach
    void tearDown() {
        UserContext.clear();
    }

    private MultipartFile mockFile(String filename, String content) {
        return new MockMultipartFile(
                "file", filename, "text/plain", content.getBytes());
    }

    @Test
    @DisplayName("startJob：上传文件 + 保存 + 创建 job + 启动 Orchestrator")
    void startJob() {
        MultipartFile file = mockFile("凡人修仙传.txt", "凡人张三丰在武当山学艺十六年...");
        ParseStartForm form = new ParseStartForm();
        form.setFile(file);
        form.setProjectId(100L);
        form.setEnableRag(true);

        long jobId = service.startJob(form);

        assertTrue(jobId > 0L);
        verify(jobMapper).insert(any(NovelParseJobDO.class));
        verify(orchestrator).runPipeline(anyLong());
    }

    @Test
    @DisplayName("startJob：指定 llmModelId → config 持久化 {\"llmModelId\":...}")
    void startJobWithLlmModelId() {
        MultipartFile file = mockFile("凡人修仙传.txt", "凡人张三丰在武当山学艺十六年...");
        ParseStartForm form = new ParseStartForm();
        form.setFile(file);
        form.setProjectId(100L);
        form.setEnableRag(true);
        form.setLlmModelId(10L);

        long jobId = service.startJob(form);

        assertTrue(jobId > 0L);
        ArgumentCaptor<NovelParseJobDO> captor = ArgumentCaptor.forClass(NovelParseJobDO.class);
        verify(jobMapper).insert(captor.capture());
        assertEquals("{\"llmModelId\":10}", captor.getValue().getConfig());
    }

    @Test
    @DisplayName("startJob：未指定 llmModelId → config 保持 {}")
    void startJobWithoutLlmModelId() {
        MultipartFile file = mockFile("a.txt", "content");
        ParseStartForm form = new ParseStartForm();
        form.setFile(file);
        form.setProjectId(100L);
        form.setEnableRag(true);

        service.startJob(form);

        ArgumentCaptor<NovelParseJobDO> captor = ArgumentCaptor.forClass(NovelParseJobDO.class);
        verify(jobMapper).insert(captor.capture());
        assertEquals("{}", captor.getValue().getConfig());
    }

    @Test
    @DisplayName("startJob：file 为 null → 抛 BizException")
    void startJobNullFile() {
        ParseStartForm form = new ParseStartForm();
        form.setFile(null);
        form.setProjectId(100L);

        assertThrows(BizException.class, () -> service.startJob(form));
        verify(orchestrator, never()).runPipeline(anyLong());
    }

    @Test
    @DisplayName("startJob：file 为空 → 抛 BizException")
    void startJobEmptyFile() {
        MultipartFile file = mockFile("empty.txt", "");
        ParseStartForm form = new ParseStartForm();
        form.setFile(file);
        form.setProjectId(100L);

        assertThrows(BizException.class, () -> service.startJob(form));
    }

    @Test
    @DisplayName("computeSha256：相同内容 → 相同 hash")
    void computeSha256Consistent() throws Exception {
        MultipartFile file1 = mockFile("a.txt", "hello world");
        MultipartFile file2 = mockFile("b.txt", "hello world");

        String hash1 = service.computeSha256(file1);
        String hash2 = service.computeSha256(file2);

        assertEquals(hash1, hash2);
        assertEquals(64, hash1.length(), "SHA-256 hex 应为 64 字符");
    }

    @Test
    @DisplayName("getJobDetail：返回 DTO 含 job + chapters + characters")
    void getJobDetail() {
        long jobId = 100L;
        NovelParseJobDO job = new NovelParseJobDO();
        job.setId(jobId);
        job.setProjectId(10L);
        job.setFileName("test.txt");
        job.setStage("CHAPTER_SPLIT");
        job.setStatus((short) 1);
        ReflectionTestUtils.setField(job, "createdBy", 10L);  // 当前用户是创建者
        when(jobMapper.selectById(jobId)).thenReturn(job);

        NovelParseChapterDO ch = new NovelParseChapterDO();
        ch.setId(1L);
        ch.setJobId(jobId);
        ch.setChapterIndex(1);
        ch.setChapterTitle("第一章");
        when(chapterMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of(ch));

        NovelParseCharacterDO character = new NovelParseCharacterDO();
        character.setId(1L);
        character.setJobId(jobId);
        character.setCharacterName("张三丰");
        character.setImportance((short) 2);
        when(characterMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of(character));

        ParseJobDetailDTO dto = service.getJobDetail(jobId);

        assertNotNull(dto);
        assertNotNull(dto.getJob());
        assertEquals("test.txt", dto.getJob().getFileName());
        assertEquals(1, dto.getChapters().size());
        assertEquals(1, dto.getCharacters().size());
    }

    @Test
    @DisplayName("getJobDetail：任务不存在 → 抛 BizException")
    void getJobDetailNotFound() {
        when(jobMapper.selectById(999L)).thenReturn(null);

        assertThrows(BizException.class, () -> service.getJobDetail(999L));
    }

    @Test
    @DisplayName("getJobDetail：非创建者非 admin → 抛 BizException")
    void getJobDetailForbidden() {
        long jobId = 100L;
        NovelParseJobDO job = new NovelParseJobDO();
        job.setId(jobId);
        ReflectionTestUtils.setField(job, "createdBy", 20L);  // 别人创建
        when(jobMapper.selectById(jobId)).thenReturn(job);

        assertThrows(BizException.class, () -> service.getJobDetail(jobId));
    }

    @Test
    @DisplayName("pauseJob：RUNNING 状态 → 切换为 PAUSED")
    void pauseJob() {
        long jobId = 100L;
        NovelParseJobDO job = new NovelParseJobDO();
        job.setId(jobId);
        ReflectionTestUtils.setField(job, "createdBy", 10L);
        job.setStatus((short) 1);  // RUNNING
        when(jobMapper.selectById(jobId)).thenReturn(job);

        service.pauseJob(jobId);

        ArgumentCaptor<NovelParseJobDO> captor = ArgumentCaptor.forClass(NovelParseJobDO.class);
        verify(jobMapper).updateById(captor.capture());
        assertEquals((short) 3, captor.getValue().getStatus(), "应切换为 PAUSED");
    }

    @Test
    @DisplayName("pauseJob：非 RUNNING 状态 → 抛 BizException")
    void pauseJobInvalidState() {
        long jobId = 100L;
        NovelParseJobDO job = new NovelParseJobDO();
        job.setId(jobId);
        ReflectionTestUtils.setField(job, "createdBy", 10L);
        job.setStatus((short) 2);  // DONE
        when(jobMapper.selectById(jobId)).thenReturn(job);

        assertThrows(BizException.class, () -> service.pauseJob(jobId));
    }

    @Test
    @DisplayName("resumeJob：PAUSED 状态 → 切换为 RUNNING + 启动 Orchestrator")
    void resumeJob() {
        long jobId = 100L;
        NovelParseJobDO job = new NovelParseJobDO();
        job.setId(jobId);
        ReflectionTestUtils.setField(job, "createdBy", 10L);
        job.setStatus((short) 3);  // PAUSED
        when(jobMapper.selectById(jobId)).thenReturn(job);

        service.resumeJob(jobId);

        verify(orchestrator).runPipeline(jobId);
    }

    @Test
    @DisplayName("cancelJob：RUNNING → CANCELED + 记录 endTime")
    void cancelJob() {
        long jobId = 100L;
        NovelParseJobDO job = new NovelParseJobDO();
        job.setId(jobId);
        ReflectionTestUtils.setField(job, "createdBy", 10L);
        job.setStatus((short) 1);  // RUNNING
        when(jobMapper.selectById(jobId)).thenReturn(job);

        service.cancelJob(jobId);

        ArgumentCaptor<NovelParseJobDO> captor = ArgumentCaptor.forClass(NovelParseJobDO.class);
        verify(jobMapper).updateById(captor.capture());
        assertEquals((short) 5, captor.getValue().getStatus(), "应切换为 CANCELED");
        assertNotNull(captor.getValue().getEndTime());
    }

    @Test
    @DisplayName("listJobs：按 projectId 筛选 + 当前用户作为 created_by 过滤")
    void listJobs() {
        // mock page 结果
        com.baomidou.mybatisplus.core.metadata.IPage<NovelParseJobDO> pageResult =
                mock(com.baomidou.mybatisplus.core.metadata.IPage.class);
        NovelParseJobDO job = new NovelParseJobDO();
        job.setId(1L);
        job.setProjectId(10L);
        ReflectionTestUtils.setField(job, "createdBy", 10L);
        when(pageResult.getRecords()).thenReturn(List.of(job));
        doReturn(pageResult).when(jobMapper).selectPage(
                any(com.baomidou.mybatisplus.extension.plugins.pagination.Page.class),
                any(LambdaQueryWrapper.class));

        List<ParseJobDetailDTO> result = service.listJobs(10L, 1, 20);

        assertEquals(1, result.size());
        // 验证 selectPage 被调用（含 LambdaQueryWrapper 条件）
        verify(jobMapper).selectPage(any(com.baomidou.mybatisplus.extension.plugins.pagination.Page.class),
                any(LambdaQueryWrapper.class));
    }

    @Test
    @DisplayName("checkOwnership：未登录 → 走非 admin 路径但 createdBy 默认 null → 抛 FORBIDDEN")
    void checkOwnershipNotLoggedIn() {
        UserContext.clear();
        long jobId = 100L;
        NovelParseJobDO job = new NovelParseJobDO();
        job.setId(jobId);
        ReflectionTestUtils.setField(job, "createdBy", null);  // null createdBy
        when(jobMapper.selectById(jobId)).thenReturn(job);

        assertThrows(BizException.class, () -> service.checkOwnership(jobId));
    }
}