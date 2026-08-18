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
import com.zzdzz.business.novel.service.parser.CharacterExtractService;
import com.zzdzz.business.novel.service.parser.internal.AbstractParseStageService;
import com.zzdzz.business.novel.service.parser.internal.BackoffRetry;
import com.zzdzz.business.novel.service.parser.internal.NovelParseJobUpdater;
import com.zzdzz.business.novel.service.parser.internal.ParseEventPublisher;
import com.zzdzz.business.novel.service.parser.internal.ParseStage;
import com.zzdzz.business.novel.service.parser.internal.RagContextBuilder;
import com.zzdzz.business.novel.service.parser.internal.StageExecutionResult;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 默认人物抽取服务（M2.4）。
 *
 * <h2>两步式流程</h2>
 * <pre>
 *   ① 加载所有章节（chapterContent）
 *   ② 逐章 LLM 抽取：每章输出 [{name, role, firstAppearance}]
 *   ③ 累积所有抽取结果（按 chapter 顺序）
 *   ④ 第二次 LLM 聚合：同名合并 + 别名归一 + description 生成 + importance 判断
 *   ⑤ 写 material(type=CHARACTER) + novel_parse_character
 * </pre>
 *
 * <h2>为什么两步</h2>
 * <p>200 万字小说的所有人物上下文会超 LLM token 上限。两步法是工业界通用做法
 * （先抽再聚合），保证每步的 prompt 在 token 上限内。</p>
 *
 * <h2>失败容忍</h2>
 * <p>第二步聚合失败 → 全任务 FAILED（不像章纲是 partial success，
 * 因为人物抽取是"质变"，半成品数据无意义）。</p>
 *
 * @author novel-generator
 * @since 2026-08-08
 */
@Slf4j
@Service
public class DefaultCharacterExtractService extends AbstractParseStageService
        implements CharacterExtractService {

    /** 解析专用人物抽取 skill code（M2.5 注册到 ai_skill_definition） */
    public static final String SKILL_CODE_PER_CHAPTER = "novel.parse.character-extract-per-chapter.v1";

    /** 跨章聚合 skill code */
    public static final String SKILL_CODE_AGGREGATE = "novel.parse.character-aggregate.v1";

    /** material type 常量 */
    public static final String MATERIAL_TYPE_CHARACTER = "CHARACTER";

    /** material.sourceType */
    public static final String SOURCE_TYPE_NOVEL_PARSE = "NOVEL_PARSE";

    /** 初始退避毫秒（生产 1000ms；单元测试可设为 1ms 加速） */
    public long initialBackoffMs = BackoffRetry.DEFAULT_INITIAL_BACKOFF_MS;

    private final NovelParseChapterMapper chapterMapper;
    private final NovelParseCharacterMapper characterMapper;
    private final NovelMaterialMapper materialMapper;
    private final SkillEngine skillEngine;
    private final RagContextBuilder ragContextBuilder;

    public DefaultCharacterExtractService(
            NovelParseJobMapper jobMapper,
            ParseEventPublisher eventPublisher,
            NovelParseJobUpdater jobUpdater,
            NovelParseChapterMapper chapterMapper,
            NovelParseCharacterMapper characterMapper,
            NovelMaterialMapper materialMapper,
            SkillEngine skillEngine,
            RagContextBuilder ragContextBuilder) {
        super(jobMapper, eventPublisher, jobUpdater);
        this.chapterMapper = chapterMapper;
        this.characterMapper = characterMapper;
        this.materialMapper = materialMapper;
        this.skillEngine = skillEngine;
        this.ragContextBuilder = ragContextBuilder;
    }

    @Override
    protected ParseStage currentStage() {
        return ParseStage.CHARACTER_EXTRACT;
    }

    @Override
    protected ParseStage nextStageOnSuccess() {
        return ParseStage.BOOK_OUTLINE;
    }

    @Override
    public StageExecutionResult doExecute(NovelParseJobDO job) {
        long jobId = job.getId();

        // ① 加载所有章节（chapterContent）
        List<NovelParseChapterDO> chapters = chapterMapper.selectList(
                new LambdaQueryWrapper<NovelParseChapterDO>()
                        .eq(NovelParseChapterDO::getJobId, jobId)
                        .orderByAsc(NovelParseChapterDO::getChapterIndex)
        );
        if (chapters.isEmpty()) {
            log.warn("[Character] jobId={} 无章节，跳过人物抽取", jobId);
            return StageExecutionResult.success();
        }

        // ② 逐章 LLM 抽取
        List<String> perChapterRaw = new ArrayList<>();
        AtomicInteger successChapters = new AtomicInteger(0);
        for (int i = 0; i < chapters.size(); i++) {
            NovelParseChapterDO chapter = chapters.get(i);
            try {
                String raw = extractPerChapter(chapter, jobId);
                if (raw != null && !raw.isBlank()) {
                    perChapterRaw.add(raw);
                    successChapters.incrementAndGet();
                }
                // 进度推送
                eventPublisher.publishStageProgress(
                        jobId, ParseStage.CHARACTER_EXTRACT,
                        i + 1, chapters.size(),
                        String.format("人物抽取进度 %d/%d", i + 1, chapters.size()));
            } catch (Exception e) {
                log.warn("[Character] jobId={} chapterId={} 抽取失败：{}",
                        jobId, chapter.getId(), e.getMessage());
                // 继续下一章（partial success）
            }
        }

        if (perChapterRaw.isEmpty()) {
            log.error("[Character] jobId={} 所有章节抽取失败，任务失败", jobId);
            return StageExecutionResult.failure(
                    "NOVEL_PARSE_CHARACTER_EXTRACT_FAILED",
                    "所有章节人物抽取失败");
        }

        // ④ 第二次 LLM 聚合
        try {
            String aggregateRaw = aggregateCharacters(jobId, perChapterRaw);
            // ⑤ 写 material + character（聚合结果已结构化为 Markdown）
            List<String> characters = parseCharacterList(aggregateRaw);
            persistCharacters(job, characters);
            log.info("[Character] jobId={} 抽取成功 {} 章，聚合出 {} 个人物",
                    jobId, successChapters.get(), characters.size());
            return StageExecutionResult.success();
        } catch (Exception e) {
            log.error("[Character] jobId={} 聚合失败：{}", jobId, e.getMessage(), e);
            return StageExecutionResult.failure(
                    "NOVEL_PARSE_CHARACTER_AGGREGATE_FAILED",
                    e.getMessage());
        }
    }

    /**
     * 单章 LLM 抽取（含指数退避）。
     */
    String extractPerChapter(NovelParseChapterDO chapter, long jobId) throws Exception {
        return BackoffRetry.execute(
                () -> invokeSkillPerChapter(chapter, jobId),
                BackoffRetry.DEFAULT_MAX_ATTEMPTS,
                initialBackoffMs,
                e -> true,  // 默认重试所有异常（2026-08-09 教训：传 null 会导致 retryable.test(e) NPE）
                null
        );
    }

    /**
     * 单次 skill 调用（逐章）。
     */
    String invokeSkillPerChapter(NovelParseChapterDO chapter, long jobId) {
        NovelParseJobDO job = jobMapper.selectById(jobId);
        SkillRequest request = SkillRequest.builder()
                .skillCode(SKILL_CODE_PER_CHAPTER)
                .userInput(chapter.getChapterContent() == null ? "" : chapter.getChapterContent())
                .var("chapterTitle", chapter.getChapterTitle() == null ? "" : chapter.getChapterTitle())
                .var("chapterIndex", String.valueOf(chapter.getChapterIndex()))
                .modelId(resolveLlmModelId(job))
                .userId(creatorUserId(job))
                .build();
        SkillResponse response = skillEngine.invoke(request);
        if (response == null || response.getContent() == null) {
            throw new RuntimeException("Skill returned empty response (temporarily unavailable, will retry)");
        }
        return response.getContent();
    }

    /**
     * 跨章聚合 LLM 调用（含指数退避）。
     */
    String aggregateCharacters(long jobId, List<String> perChapterRaw) throws Exception {
        NovelParseJobDO job = jobMapper.selectById(jobId);
        Long modelId = resolveLlmModelId(job);
        Long userId = creatorUserId(job);
        return BackoffRetry.execute(
                () -> invokeSkillAggregate(perChapterRaw, modelId, userId),
                BackoffRetry.DEFAULT_MAX_ATTEMPTS,
                initialBackoffMs,
                e -> true,  // 默认重试所有异常（同上，避免 retryable.test(e) NPE）
                null
        );
    }

    /**
     * 单次 skill 调用（聚合）。
     */
    String invokeSkillAggregate(List<String> perChapterRaw) {
        return invokeSkillAggregate(perChapterRaw, null, null);
    }

    /**
     * 单次 skill 调用（聚合），支持指定解析模型。
     */
    String invokeSkillAggregate(List<String> perChapterRaw, Long modelId, Long userId) {
        String joinedRaw = String.join("\n\n---\n\n", perChapterRaw);
        SkillRequest request = SkillRequest.builder()
                .skillCode(SKILL_CODE_AGGREGATE)
                .userInput(joinedRaw)
                .modelId(modelId)
                .userId(userId)
                .build();
        SkillResponse response = skillEngine.invoke(request);
        if (response == null || response.getContent() == null) {
            throw new RuntimeException("Skill returned empty response (temporarily unavailable, will retry)");
        }
        return response.getContent();
    }

    /**
     * 解析聚合结果为人物列表（每行一个，name | aliases | importance | description）。
     *
     * <p>实际生产中应该解析 JSON / YAML；M2.4 简化按行解析。</p>
     */
    List<String> parseCharacterList(String aggregateRaw) {
        List<String> result = new ArrayList<>();
        if (aggregateRaw == null) return result;
        for (String line : aggregateRaw.split("\n")) {
            String trimmed = line.trim();
            if (!trimmed.isEmpty() && !trimmed.startsWith("#")) {
                result.add(trimmed);
            }
        }
        return result;
    }

    /**
     * 持久化人物到 material + novel_parse_character。
     *
     * <p>2026-08-09 增强：</p>
     * <ul>
     *   <li>使用 Set 去重（同一 job 内 characterName 重复时跳过）</li>
     *   <li>catch DuplicateKeyException 容错（极端场景：LLM 返回同名角色）</li>
     *   <li>characterName 额外限制 30 字符以内，避免中英混排名占太多空间导致重复</li>
     * </ul>
     */
    void persistCharacters(NovelParseJobDO job, List<String> characters) {
        Set<String> usedNames = new HashSet<>();
        for (String charLine : characters) {
            String name = extractField(charLine, 0);
            String description = charLine;

            // 过滤无效角色名
            if (name == null || name.trim().isEmpty() || name.length() < 2
                    || name.matches("^[\\{\\}\\[\\]<>\\(\\)]+$")) {
                log.warn("[Character] jobId={} 跳过无效角色行: {}", job.getId(), truncateForLog(charLine, 80));
                continue;
            }

            // Set 去重
            if (!usedNames.add(name)) {
                log.warn("[Character] jobId={} 跳过重复角色名: {}", job.getId(), truncateForLog(name, 50));
                continue;
            }

            try {
                NovelMaterialDO material = new NovelMaterialDO();
                material.setProjectId(job.getProjectId());
                material.setType(MATERIAL_TYPE_CHARACTER);
                material.setCode("MIX-CHAR-" + java.util.UUID.randomUUID().toString().substring(0, 8).toUpperCase());
                String safeName = name;
                String _safeTitle = (safeName.length() > 200 ? safeName.substring(0, 200) + "…" : safeName) + " - 人物设定";
                material.setTitle(_safeTitle.length() > 510 ? _safeTitle.substring(0, 510) : _safeTitle);
                material.setContent(description);
                material.setSourceType(SOURCE_TYPE_NOVEL_PARSE);
                material.setStatus((short) 0);
                material.setUseCount(0);
                materialMapper.insert(material);

                NovelParseCharacterDO character = new NovelParseCharacterDO();
                character.setJobId(job.getId());
                character.setProjectId(job.getProjectId());
                character.setCharacterName(name.length() > 255 ? name.substring(0, 255) : name);
                character.setDescription(description);
                character.setMaterialId(material.getId());
                character.setExtractionStatus((short) 2);
                character.setImportance((short) 1);
                characterMapper.insert(character);
            } catch (org.springframework.dao.DuplicateKeyException e) {
                // 极端场景：同一人物被 LLM 返回了两次（稀有，但 LLM 会重复输出）
                log.warn("[Character] jobId={} DuplicateKey 跳过重复角色: {}", job.getId(), truncateForLog(name, 50));
            }
        }
    }

    private static String truncateForLog(String s, int maxLen) {
        if (s == null) return "";
        return s.length() > maxLen ? s.substring(0, maxLen) + "…" : s;
    }

    /**
     * 解析 LLM 返回的角色行，取第 index 个字段。
     *
     * <p>2026-08-09 增强：聚合 skill 偶尔返回 markdown bullet 格式（"- 角色名 - 描述"），
     * 没有 | 分隔符时整行会被误当成 name，导致 unique 冲突（带"-"前后缀）。
     * 修复：剥掉行首 markdown bullet，无 | 时取前 50 字符作为 name。</p>
     */
    private String extractField(String line, int index) {
        if (line == null) return null;
        String trimmed = line.trim();
        // 1. 剥掉行首 markdown bullet
        if (trimmed.startsWith("-") || trimmed.startsWith("*") || trimmed.startsWith("•")) {
            trimmed = trimmed.substring(1).trim();
        } else if (trimmed.matches("^\\d+\\..*")) {
            trimmed = trimmed.replaceFirst("^\\d+\\.", "").trim();
        }
        // 2. 按 | 切分
        String[] parts = trimmed.split("\\|");
        if (index < parts.length) {
            String field = parts[index].trim();
            // 3. 无 | 分隔（整行在 parts[0]）时，取前 50 字符作为 name
            if (index == 0 && parts.length == 1 && field.length() > 50) {
                field = field.substring(0, 50);
            }
            return field;
        }
        return trimmed.length() > 50 ? trimmed.substring(0, 50) : trimmed;
    }
}