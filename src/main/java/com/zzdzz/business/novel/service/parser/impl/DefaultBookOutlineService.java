package com.zzdzz.business.novel.service.parser.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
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
import com.zzdzz.business.novel.service.parser.BookOutlineService;
import com.zzdzz.business.novel.service.parser.internal.AbstractParseStageService;
import com.zzdzz.business.novel.service.parser.internal.BackoffRetry;
import com.zzdzz.business.novel.service.parser.internal.NovelParseJobUpdater;
import com.zzdzz.business.novel.service.parser.internal.ParseEventPublisher;
import com.zzdzz.business.novel.service.parser.internal.ParseStage;
import com.zzdzz.business.novel.service.parser.internal.StageExecutionResult;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 默认全书大纲生成服务（M2.4）。
 *
 * <h2>职责</h2>
 * <p>阶段④：聚合所有章纲 + 人物列表 → LLM 生成 3000-5000 字全书大纲。</p>
 *
 * <h2>流程</h2>
 * <pre>
 *   ① 加载所有 chapter.outline_content
 *   ② 加载所有 character.description
 *   ③ 一次 LLM 调用生成全书大纲
 *   ④ 写 material(type=BOOK_OUTLINE)
 * </pre>
 *
 * <h2>失败容忍</h2>
 * <p>全书大纲生成失败 → 全任务 FAILED（与人物抽取策略一致，"质变" 数据无 partial success）。</p>
 *
 * @author novel-generator
 * @since 2026-08-08
 */
@Slf4j
@Service
public class DefaultBookOutlineService extends AbstractParseStageService
        implements BookOutlineService {

    /** 解析专用全书大纲 skill code（M2.5 注册到 ai_skill_definition） */
    public static final String SKILL_CODE = "novel.parse.book-outline.v1";

    /** material type 常量 */
    public static final String MATERIAL_TYPE_BOOK_OUTLINE = "BOOK_OUTLINE";

    /** material.sourceType */
    public static final String SOURCE_TYPE_NOVEL_PARSE = "NOVEL_PARSE";

    /** 初始退避毫秒（生产 1000ms；单元测试可设为 1ms 加速） */
    public long initialBackoffMs = BackoffRetry.DEFAULT_INITIAL_BACKOFF_MS;

    private final NovelParseChapterMapper chapterMapper;
    private final NovelParseCharacterMapper characterMapper;
    private final NovelMaterialMapper materialMapper;
    private final SkillEngine skillEngine;

    public DefaultBookOutlineService(
            NovelParseJobMapper jobMapper,
            ParseEventPublisher eventPublisher,
            NovelParseJobUpdater jobUpdater,
            NovelParseChapterMapper chapterMapper,
            NovelParseCharacterMapper characterMapper,
            NovelMaterialMapper materialMapper,
            SkillEngine skillEngine) {
        super(jobMapper, eventPublisher, jobUpdater);
        this.chapterMapper = chapterMapper;
        this.characterMapper = characterMapper;
        this.materialMapper = materialMapper;
        this.skillEngine = skillEngine;
    }

    @Override
    protected ParseStage currentStage() {
        return ParseStage.BOOK_OUTLINE;
    }

    @Override
    protected ParseStage nextStageOnSuccess() {
        return ParseStage.COMPLETED;
    }

    @Override
    public StageExecutionResult doExecute(NovelParseJobDO job) {
        long jobId = job.getId();

        // ① 加载所有章纲（仅 outline_status=2 已生成）
        List<NovelParseChapterDO> chapters = chapterMapper.selectList(
                new LambdaQueryWrapper<NovelParseChapterDO>()
                        .eq(NovelParseChapterDO::getJobId, jobId)
                        .eq(NovelParseChapterDO::getOutlineStatus, 2)
                        .orderByAsc(NovelParseChapterDO::getChapterIndex)
        );
        if (chapters.isEmpty()) {
            log.warn("[BookOutline] jobId={} 无已生成章纲，跳过全书大纲", jobId);
            return StageExecutionResult.success();
        }

        // ② 加载所有人物
        List<NovelParseCharacterDO> characters = characterMapper.selectList(
                new LambdaQueryWrapper<NovelParseCharacterDO>()
                        .eq(NovelParseCharacterDO::getJobId, jobId)
        );

        // ③ 一次 LLM 调用生成全书大纲
        try {
            String outlineContent = generateBookOutline(chapters, characters, jobId);

            // ④ 写 material
            NovelMaterialDO material = new NovelMaterialDO();
            material.setProjectId(job.getProjectId());
            material.setType(MATERIAL_TYPE_BOOK_OUTLINE);
            material.setCode("MIX-BKOUT-" + java.util.UUID.randomUUID().toString().substring(0, 8).toUpperCase());
            material.setTitle("全书大纲 - 解析产出");
            material.setContent(outlineContent);
            material.setSourceType(SOURCE_TYPE_NOVEL_PARSE);
            material.setStatus((short) 0);
            material.setUseCount(0);
            materialMapper.insert(material);

            log.info("[BookOutline] jobId={} 全书大纲生成成功，materialId={}", jobId, material.getId());
            return StageExecutionResult.success();
        } catch (Exception e) {
            log.error("[BookOutline] jobId={} 生成失败：{}", jobId, e.getMessage(), e);
            return StageExecutionResult.failure(
                    "NOVEL_PARSE_BOOK_OUTLINE_FAILED", e.getMessage());
        }
    }

    /**
     * 单次 LLM 调用（含指数退避）。
     */
    String generateBookOutline(List<NovelParseChapterDO> chapters,
                                List<NovelParseCharacterDO> characters,
                                long jobId) throws Exception {
        // 用户指定解析模型（仅解析一次，重试循环复用）
        NovelParseJobDO job = jobMapper.selectById(jobId);
        Long modelId = resolveLlmModelId(job);
        Long userId = creatorUserId(job);
        return BackoffRetry.execute(
                () -> invokeSkill(chapters, characters, modelId, userId),
                BackoffRetry.DEFAULT_MAX_ATTEMPTS,
                initialBackoffMs,
                e -> e != null && (e.getMessage() == null
                            || e.getMessage().toLowerCase().contains("temporarily")
                            || e.getMessage().toLowerCase().contains("timeout")
                            || e.getMessage().toLowerCase().contains("rate limit")),
                null
        );
    }

    /**
     * 单次 skill 调用（兼容测试 / 未指定模型场景，回退默认模型）。
     */
    String invokeSkill(List<NovelParseChapterDO> chapters,
                       List<NovelParseCharacterDO> characters) {
        return invokeSkill(chapters, characters, null, null);
    }

    /**
     * 单次 skill 调用，支持指定解析模型。
     */
    String invokeSkill(List<NovelParseChapterDO> chapters,
                       List<NovelParseCharacterDO> characters,
                       Long modelId, Long userId) {
        StringBuilder userInput = new StringBuilder();
        userInput.append("# 章纲列表\n\n");
        for (NovelParseChapterDO ch : chapters) {
            userInput.append("## 第").append(ch.getChapterIndex()).append("章 ")
                    .append(ch.getChapterTitle()).append("\n");
            if (ch.getOutlineContent() != null) {
                userInput.append(ch.getOutlineContent()).append("\n\n");
            }
        }
        userInput.append("\n# 人物列表\n\n");
        for (NovelParseCharacterDO ch : characters) {
            userInput.append("- ").append(ch.getCharacterName()).append(": ");
            if (ch.getDescription() != null) {
                userInput.append(ch.getDescription());
            }
            userInput.append("\n");
        }

        SkillRequest request = SkillRequest.builder()
                .skillCode(SKILL_CODE)
                .userInput(userInput.toString())
                .var("chapterCount", String.valueOf(chapters.size()))
                .var("characterCount", String.valueOf(characters.size()))
                .modelId(modelId)
                .userId(userId)
                .build();
        SkillResponse response = skillEngine.invoke(request);
        if (response == null || response.getContent() == null || response.getContent().isBlank()) {
            throw new RuntimeException("Skill returned empty response (temporarily unavailable, will retry)");
        }
        return response.getContent();
    }
}