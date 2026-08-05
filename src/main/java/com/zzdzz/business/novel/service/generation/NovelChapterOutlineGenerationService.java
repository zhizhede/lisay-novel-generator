package com.zzdzz.business.novel.service.generation;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zzdzz.ai.skill.model.SkillRequest;
import com.zzdzz.ai.skill.model.SkillResponse;
import com.zzdzz.business.novel.api.dto.ChapterOutlineGenReq;
import com.zzdzz.business.novel.api.dto.ChapterOutlineGenResp;
import com.zzdzz.business.novel.common.NovelConstants;
import com.zzdzz.business.novel.persistence.entity.NovelChapterOutlineDO;
import com.zzdzz.business.novel.persistence.mapper.NovelChapterOutlineMapper;
import com.zzdzz.common.result.ResultCode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.Map;

/**
 * 章节细纲生成服务（P3 Day 3）。
 *
 * <p>流程：
 * <ol>
 *   <li>状态机推进 chapter_outline: 0/5 → 1 → 2 | 5</li>
 *   <li>解析 AI 返回的 JSON：title / summary / conflict / emotionArc / keyScenes / wordCountTarget</li>
 *   <li>回写到 chapter_outline 字段（不另存快照）</li>
 *   <li>version_tag 自增（业务版本号，非乐观锁）</li>
 * </ol>
 *
 * <p><b>为什么不另存快照</b>：细纲是过程产物，反复迭代，最终消费方是章节生成。
 * 若需要细纲多版本，可在 V2 加 chapter_outline_version 表。
 *
 * @author novel-generator
 * @since P3 Day 3 (2026-08-01)
 */
@Slf4j
@Service
public class NovelChapterOutlineGenerationService
        extends AbstractGenerationService<NovelChapterOutlineDO, ChapterOutlineGenReq, ChapterOutlineGenResp> {

    private final NovelChapterOutlineMapper chapterOutlineMapper;
    private final ChapterGenContextLoader contextLoader;
    private final ObjectMapper objectMapper;

    private static final String VERSION_TAG_PREFIX = "v";

    public NovelChapterOutlineGenerationService(
            com.zzdzz.ai.skill.engine.SkillEngine skillEngine,
            org.springframework.transaction.support.TransactionTemplate transactionTemplate,
            NovelChapterOutlineMapper chapterOutlineMapper,
            ChapterGenContextLoader contextLoader,
            ObjectMapper objectMapper) {
        super(skillEngine, transactionTemplate);
        this.chapterOutlineMapper = chapterOutlineMapper;
        this.contextLoader = contextLoader;
        this.objectMapper = objectMapper;
    }

    /**
     * 业务方法：生成章节细纲（同步阻塞）。
     */
    @Transactional
    public ChapterOutlineGenResp generateChapterOutline(ChapterOutlineGenReq req) {
        long start = System.currentTimeMillis();
        ChapterOutlineGenResp resp = generate(req);
        long cost = System.currentTimeMillis() - start;
        return resp.toBuilder().costMillis(cost).build();
    }

    // ============================================================
    // AbstractGenerationService 实现
    // ============================================================

    @Override
    protected String getSkillCode() {
        // P3 Day 3: 新增的 skill novel.chapter-outline.v1
        return "novel.chapter-outline.v1";
    }

    @Override
    protected NovelChapterOutlineDO getEntityForUpdate(ChapterOutlineGenReq req) {
        return chapterOutlineMapper.selectById(req.getChapterOutlineId());
    }

    @Override
    protected SkillRequest buildSkillRequest(ChapterOutlineGenReq req, NovelChapterOutlineDO entity) {
        ChapterGenContext ctx = contextLoader.loadForChapterOutline(entity.getId(), req.getUserInput());
        return SkillRequest.builder()
            .skillCode(getSkillCode())
            .userInput(req.getUserInput())
            .vars(toVarMap(ctx))
            .build();
    }

    @Override
    protected void handleSuccess(NovelChapterOutlineDO entity, SkillResponse skillResp) {
        String raw = skillResp.getContent() == null ? "" : skillResp.getContent();
        // 修真 P3 Day 4 #2：宽容提取 JSON（兼容 think chain / XML 碎片 / 围栏）
        raw = extractJson(raw);
        if (raw.isEmpty()) {
            throw new IllegalStateException("AI 返回内容为空");
        }

        JsonNode root;
        try {
            root = objectMapper.readTree(raw);
        } catch (Exception e) {
            throw new IllegalStateException("AI 返回非合法 JSON: " + truncate(e.getMessage(), 200), e);
        }

        String title = textOrNull(root, "title");
        String summary = textOrNull(root, "summary");
        String conflict = textOrNull(root, "conflict");
        String emotionArc = textOrNull(root, "emotionArc");
        Integer wordCountTarget = intOrNull(root, "wordCountTarget");
        String keyScenesJson = root.has("keyScenes") ? root.get("keyScenes").toString() : null;

        if (title != null) entity.setTitle(title);
        if (summary != null) entity.setSummary(summary);
        if (conflict != null) entity.setConflict(conflict);
        if (emotionArc != null) entity.setEmotionArc(emotionArc);
        if (wordCountTarget != null) entity.setWordCountTarget(wordCountTarget);
        if (keyScenesJson != null) entity.setKeyScenes(keyScenesJson);

        // 业务版本号自增
        entity.setVersionTag(VERSION_TAG_PREFIX + nextOutlineVersionTag(entity.getVersionTag()));
        entity.setErrorMessage(null);
    }

    @Override
    protected ChapterOutlineGenResp buildResponse(NovelChapterOutlineDO entity, SkillResponse skillResp) {
        return ChapterOutlineGenResp.builder()
            .chapterOutlineId(entity.getId())
            .versionTag(entity.getVersionTag())
            .summary(entity.getSummary())
            .conflict(entity.getConflict())
            .emotionArc(entity.getEmotionArc())
            .keyScenes(entity.getKeyScenes())
            .status((int) NovelConstants.STATUS_GENERATED)
            .modelCode(skillResp.getUsedModel())
            .build();
    }

    @Override
    protected void setGeneratingStatus(NovelChapterOutlineDO entity) {
        entity.setStatus((short) NovelConstants.STATUS_GENERATING);
        entity.setErrorMessage(null);
    }

    @Override
    protected void setGeneratedStatus(NovelChapterOutlineDO entity) {
        entity.setStatus((short) NovelConstants.STATUS_GENERATED);
    }

    @Override
    protected void setFailedStatus(NovelChapterOutlineDO entity, String errorMessage) {
        entity.setStatus((short) NovelConstants.STATUS_GENERATION_FAILED);
        entity.setErrorMessage(errorMessage);
    }

    @Override
    protected ResultCode deriveNotFoundCode() {
        return ResultCode.NOVEL_CHAPTER_OUTLINE_NOT_FOUND;
    }

    @Override
    protected ResultCode deriveGenerationFailedCode() {
        return ResultCode.NOVEL_CHAPTER_OUTLINE_GENERATION_FAILED;
    }

    @Override
    protected void updateEntity(NovelChapterOutlineDO entity) {
        chapterOutlineMapper.updateById(entity);
    }

    // ============================================================
    // 私有辅助
    // ============================================================

    private int nextOutlineVersionTag(String currentTag) {
        if (currentTag == null || currentTag.isBlank()) return 1;
        try {
            return Integer.parseInt(currentTag.substring(VERSION_TAG_PREFIX.length())) + 1;
        } catch (Exception e) {
            return 1;
        }
    }

    private static String textOrNull(JsonNode root, String field) {
        JsonNode n = root.get(field);
        return n == null || n.isNull() ? null : n.asText();
    }

    private static Integer intOrNull(JsonNode root, String field) {
        JsonNode n = root.get(field);
        return n == null || !n.isNumber() ? null : n.asInt();
    }

    /** 去除 ```json ... ``` 围栏 */
    private static String stripCodeFence(String s) {
        if (s == null) return "";
        String trimmed = s.trim();
        if (trimmed.startsWith("```")) {
            int firstLineEnd = trimmed.indexOf('\n');
            if (firstLineEnd > 0) {
                trimmed = trimmed.substring(firstLineEnd + 1);
            }
            if (trimmed.endsWith("```")) {
                trimmed = trimmed.substring(0, trimmed.length() - 3);
            }
        }
        return trimmed.trim();
    }

    /**
     * 修真 P3 Day 4 #2：宽容地从 LLM 输出中提取 JSON。
     * MiniMax-M3 等模型偶尔会泄露 thinking chain（<think>...</think>）、
     * XML/HTML 片段（<...>）或前后说明文字，导致严格 JSON 解析失败。
     *
     * 提取策略（按顺序尝试）：
     * 1. 去掉 ```json``` 围栏
     * 2. 去掉 <think>...</think> 思考链块
     * 3. 去掉首尾的说明文字（找第一个 { 或 [ 和最后一个 } 或 ]）
     */
    static String extractJson(String raw) {
        if (raw == null) return "";
        String s = raw.trim();
        if (s.isEmpty()) return s;

        // 1) ```json``` 围栏
        s = stripCodeFence(s);

        // 2) <think>...</think> 块（DeepSeek/MiniMax-M3 思考链泄露）
        s = s.replaceAll("(?is)<think\\b[^>]*>.*?</think>", "");
        s = s.replaceAll("(?is)<think\\b[^>]*>.*$", ""); // 未闭合的尾巴

        // 3) 找第一个 { 或 [ 作为起点
        int jsonStart = -1;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '{' || c == '[') {
                jsonStart = i;
                break;
            }
        }
        if (jsonStart > 0) {
            s = s.substring(jsonStart);
        }

        // 4) 找最后一个 } 或 ] 作为终点
        int jsonEnd = -1;
        for (int i = s.length() - 1; i >= 0; i--) {
            char c = s.charAt(i);
            if (c == '}' || c == ']') {
                jsonEnd = i + 1;
                break;
            }
        }
        if (jsonEnd > 0 && jsonEnd < s.length()) {
            s = s.substring(0, jsonEnd);
        }

        return s.trim();
    }

    private static Map<String, String> toVarMap(ChapterGenContext ctx) {
        Map<String, String> vars = new HashMap<>();
        vars.put("projectTitle", ctx.getProjectTitle());
        vars.put("genre", ctx.getGenre());
        vars.put("outlineTitle", ctx.getOutlineTitle());
        vars.put("outlineSummary", ctx.getOutlineSummary());
        vars.put("chapterNo", String.valueOf(ctx.getChapterNo()));
        vars.put("chapterTitle", ctx.getChapterTitle());
        vars.put("previousChapterSummary", ctx.getPreviousChapterSummary());
        // P4 SPI L1: 4 层结构（替换旧 characters 字段）
        vars.put("activeCharacterProfiles", ctx.getActiveCharacterProfiles());
        // P4 SPI L3: 全文宏观
        vars.put("macroContext", ctx.getMacroContext());
        vars.put("userInput", ctx.getUserInput());
        vars.put("wordCountTarget", String.valueOf(ctx.getWordCountTarget()));
        return vars;
    }
}