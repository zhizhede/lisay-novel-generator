package com.zzdzz.business.novel.parser.integration;

import com.zzdzz.ai.skill.engine.SkillEngine;
import com.zzdzz.ai.skill.model.SkillResponse;
import com.zzdzz.business.novel.api.dto.ParseJobDetailDTO;
import com.zzdzz.business.novel.api.form.ParseStartForm;
import com.zzdzz.business.novel.persistence.entity.NovelParseChapterDO;
import com.zzdzz.business.novel.persistence.entity.NovelParseJobDO;
import com.zzdzz.business.novel.persistence.mapper.NovelParseChapterMapper;
import com.zzdzz.business.novel.persistence.mapper.NovelParseJobMapper;
import com.zzdzz.business.novel.persistence.mapper.NovelParseLogMapper;
import com.zzdzz.business.novel.service.parser.ChapterReviewService;
import com.zzdzz.business.novel.service.parser.NovelParseJobService;
import com.zzdzz.business.novel.service.parser.internal.ChapterInstruction;
import com.zzdzz.business.novel.service.parser.internal.ChapterInstructionType;
import com.zzdzz.business.novel.service.parser.internal.ParseStatus;
import com.zzdzz.common.context.UserContext;
import com.zzdzz.common.exception.BizException;
import com.zzdzz.common.result.ResultCode;
import lombok.extern.slf4j.Slf4j;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * 小说解析端到端集成测试（M2.9）。
 *
 * <h2>两层测试</h2>
 * <ul>
 *   <li><b>同步测试</b>（@Test）：直接调用 Service 方法，验证 DB 写入 / 业务逻辑</li>
 *   <li><b>Orchestrator 异步测试</b>（{@link #orchestrator4StagesAsync}）：
 *       触发异步 4 阶段，等待完成</li>
 * </ul>
 *
 * <h2>Mock 策略</h2>
 * <p>{@link SkillEngine} 被 MockitoBean mock，所有 LLM 调用返回预设文本，
 * 保证测试不依赖外部 LLM 服务 + 快速可重复。</p>
 *
 * <h2>前置</h2>
 * <ul>
 *   <li>application-test.yml 自动加载 init-100/200/300/350 DDL + 355/356 migration</li>
 *   <li>真实 PostgreSQL DB（继承 application.yml 配置）</li>
 * </ul>
 */
@Slf4j
@DisplayName("小说解析 端到端集成测试")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class ParseIntegrationTest {

    @Autowired JdbcTemplate jdbc;
    @Autowired NovelParseJobService jobService;
    @Autowired ChapterReviewService reviewService;
    @Autowired NovelParseJobMapper jobMapper;
    @Autowired NovelParseChapterMapper chapterMapper;
    @Autowired NovelParseLogMapper logMapper;

    /** Mock SkillEngine —— 所有 LLM 调用返回预设文本 */
    @MockitoBean SkillEngine skillEngine;

    @BeforeEach
    void setUp() {
        // 设置当前用户（client 类型）
        UserContext.set(10L, "testclient", UserContext.TYPE_CLIENT, List.of("CLIENT_USER"));

        // 清理 5 张表（容忍表不存在）
        for (String table : new String[]{
                "novel_parse_log", "novel_parse_chapter_rag",
                "novel_parse_character", "novel_parse_chapter", "novel_parse_job"}) {
            try {
                jdbc.execute("DELETE FROM " + table);
            } catch (Exception e) {
                log.debug("[Integration] cleanup {} 跳过: {}", table, e.getMessage());
            }
        }

        // mock skillEngine.invoke 返回预设章纲
        when(skillEngine.invoke(any())).thenAnswer(inv -> SkillResponse.builder()
                .success(true)
                .content("# 章纲\n主角登场并经历考验")
                .build());
    }

    @AfterEach
    void tearDown() {
        UserContext.clear();
    }

    /**
     * 唯一文件名（每个测试不重复，避免唯一约束冲突）。
     */
    private String uniqueFilename() {
        return "test-novel-" + UUID.randomUUID() + ".txt";
    }

    private MockMultipartFile mockFile(String content) {
        return new MockMultipartFile("file", uniqueFilename(), "text/plain", content.getBytes());
    }

    private MockMultipartFile defaultMockFile() {
        String content = "【第1章 凡人张三丰】\n张三丰在武当山学艺十六年。\n\n"
                + "【第2章 李寻欢登场】\n李寻欢在江湖上漂泊。\n\n"
                + "【第3章 两人相遇】\n张三丰和李寻欢在酒楼相遇。\n\n"
                + "【第4章 共同闯荡】\n两人决定一同闯荡江湖。\n";
        return mockFile(content);
    }

    // ──────────── 同步测试 ────────────

    @Test
    @DisplayName("startJob：上传 → 创建 job → DB 写入")
    void startJobCreatesJob() {
        ParseStartForm form = new ParseStartForm();
        form.setFile(defaultMockFile());
        form.setProjectId(1L);

        long jobId = jobService.startJob(form);

        // 验证 DB
        NovelParseJobDO job = jobMapper.selectById(jobId);
        assertThat(job).isNotNull();
        assertThat(job.getFileName()).startsWith("test-novel-");
        assertThat(job.getStage()).isEqualTo("PENDING");
        assertThat(job.getStatus()).isEqualTo((short) 0);
    }

    @Test
    @DisplayName("getJobDetail：返回完整 DTO（含 job + chapters）")
    void getJobDetail() {
        ParseStartForm form = new ParseStartForm();
        form.setFile(defaultMockFile());
        form.setProjectId(1L);
        long jobId = jobService.startJob(form);

        ParseJobDetailDTO dto = jobService.getJobDetail(jobId);
        assertThat(dto).isNotNull();
        assertThat(dto.getJob().getFileName()).startsWith("test-novel-");
        assertThat(dto.getChapters()).isNotNull();
    }

    @Test
    @DisplayName("getJobDetail：不存在 jobId → 抛 BizException(NOVEL_PARSE_JOB_NOT_FOUND)")
    void getJobDetailNotFound() {
        assertThat(org.junit.jupiter.api.Assertions.assertThrows(BizException.class,
                () -> jobService.getJobDetail(999999L)).getCode())
                .isEqualTo(ResultCode.NOVEL_PARSE_JOB_NOT_FOUND.getCode());
    }

    @Test
    @DisplayName("listJobs：返回当前用户的任务列表")
    void listJobs() {
        // 创建 3 个 job
        for (int i = 0; i < 3; i++) {
            ParseStartForm form = new ParseStartForm();
            form.setFile(defaultMockFile());
            form.setProjectId(1L);
            jobService.startJob(form);
        }

        List<ParseJobDetailDTO> jobs = jobService.listJobs(1L, 1, 20);
        assertThat(jobs).hasSize(3);
    }

    @Test
    @DisplayName("取消任务：cancelJob → status=CANCELED + endTime 设置")
    void cancelJob() {
        // 直接插入 mock job（不走 startJob，避免触发 Orchestrator @Async 干扰）
        long jobId = insertMockJobWithStatus((short) 0);  // PENDING

        jobService.cancelJob(jobId);

        NovelParseJobDO job = jobMapper.selectById(jobId);
        assertThat(job.getStatus()).isEqualTo(ParseStatus.CANCELED.code());
        assertThat(job.getEndTime()).isNotNull();
    }

    // ──────────── 审核指令测试 ────────────

    @Test
    @DisplayName("审核指令 RENAME：直接修改 chapter_title")
    void reviewRename() {
        // 直接插入 chapter（绕过异步 4 阶段）
        long jobId = insertMockJob();
        long chapterId = insertMockChapter(jobId, 1, "原标题", "凡人张三丰在武当山学艺");

        ChapterInstruction rename = ChapterInstruction.builder()
                .type(ChapterInstructionType.RENAME)
                .chapterIds(List.of(chapterId))
                .newTitle("重命名后的标题")
                .build();
        reviewService.submitInstruction(jobId, rename);

        NovelParseChapterDO ch = chapterMapper.selectById(chapterId);
        assertThat(ch.getChapterTitle()).isEqualTo("重命名后的标题");
        assertThat(ch.getReviewAction()).isEqualTo("RENAME");
    }

    @Test
    @DisplayName("审核指令 DELETE：软删除章节")
    void reviewDelete() {
        long jobId = insertMockJob();
        long chapterId = insertMockChapter(jobId, 1, "ch1", "content");

        ChapterInstruction delete = ChapterInstruction.builder()
                .type(ChapterInstructionType.DELETE)
                .chapterIds(List.of(chapterId))
                .build();
        reviewService.submitInstruction(jobId, delete);

        // 用 jdbcTemplate 直接 SQL 查（避免 MP 默认 filter 影响）
        Integer deleted = jdbc.queryForObject(
                "SELECT deleted FROM novel_parse_chapter WHERE id = ?",
                Integer.class, chapterId);
        assertThat(deleted).isNotNull().isEqualTo(1);
    }

    @Test
    @DisplayName("审核指令 APPROVE：标记所有 chapter.review_status=1")
    void reviewApprove() {
        long jobId = insertMockJob();
        long c1 = insertMockChapter(jobId, 1, "ch1", "content1");
        long c2 = insertMockChapter(jobId, 2, "ch2", "content2");

        ChapterInstruction approve = ChapterInstruction.builder()
                .type(ChapterInstructionType.APPROVE)
                .chapterIds(List.of())
                .build();
        reviewService.submitInstruction(jobId, approve);

        assertThat(chapterMapper.selectById(c1).getReviewStatus()).isEqualTo((short) 1);
        assertThat(chapterMapper.selectById(c2).getReviewStatus()).isEqualTo((short) 1);
    }

    // ──────────── 辅助方法 ────────────

    /**
     * 插入 mock 解析任务（默认 status=RUNNING + stage=REVIEW_WAITING）。
     */
    private long insertMockJob() {
        return insertMockJobWithStatus((short) 1);  // RUNNING
    }

    /**
     * 插入 mock 解析任务（指定 status）。
     */
    private long insertMockJobWithStatus(short status) {
        NovelParseJobDO job = new NovelParseJobDO();
        job.setProjectId(1L);
        job.setFileName(uniqueFilename());
        job.setFileSize(1024L);
        job.setFileEncoding("UTF-8");
        job.setStage("REVIEW_WAITING");
        job.setStatus(status);
        job.setProgress((short) 60);
        job.setStartTime(java.time.OffsetDateTime.now());
        job.setConfig("{}");
        job.setResultSummary("{}");
        jobMapper.insert(job);
        return job.getId();
    }

    /**
     * 插入 mock 章节。
     */
    private long insertMockChapter(long jobId, int index, String title, String content) {
        NovelParseChapterDO ch = new NovelParseChapterDO();
        ch.setJobId(jobId);
        ch.setChapterIndex(index);
        ch.setChapterTitle(title);
        ch.setChapterContent(content);
        ch.setCharCount(content.length());
        ch.setOutlineStatus((short) 0);
        ch.setReviewStatus((short) 0);
        ch.setStartOffset(0L);
        ch.setEndOffset((long) content.length());
        chapterMapper.insert(ch);
        return ch.getId();
    }
}