package com.zzdzz.business.novel.service.generation;

import com.zzdzz.ai.skill.model.SkillRequest;
import com.zzdzz.ai.skill.model.SkillResponse;
import com.zzdzz.business.novel.api.dto.ChapterGenReq;
import com.zzdzz.business.novel.api.dto.ChapterGenResp;
import com.zzdzz.business.novel.common.NovelConstants;
import com.zzdzz.business.novel.persistence.entity.NovelChapterDO;
import com.zzdzz.business.novel.persistence.entity.NovelChapterVersionDO;
import com.zzdzz.business.novel.persistence.mapper.NovelChapterMapper;
import com.zzdzz.business.novel.persistence.mapper.NovelChapterVersionMapper;
import com.zzdzz.common.result.ResultCode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.Map;

/**
 * 章节正文生成服务（P3 Day 3 主交付物）。
 *
 * <p>流程：
 * <ol>
 *   <li>状态机推进 chapter: 0/5 → 1 (GENERATING) → 2 (GENERATED) | 5 (FAILED)</li>
 *   <li>每生成一次创建新 chapter_version 快照（不覆盖历史）</li>
 *   <li>chapter.current_version_id + current_version_tag + word_count 同步更新</li>
 *   <li>本方法<b>不加</b> {@code @Transactional}：AI 调用是分钟级长任务，外层事务会
 *       造成长事务占用连接 + "生成中/失败"状态随回滚而丢失；改为逐条自动提交，
 *       由 {@link GenerationTimeoutRecoveryService} 兜底超时恢复。</li>
 * </ol>
 *
 * <p><b>多版本语义</b>：
 * <ul>
 *   <li>章节是"内容容器"，current_version_id 指向当前激活版本</li>
 *   <li>每次生成/编辑都新建一行 chapter_version，历史可回溯</li>
 *   <li>导出从 current_version_id 取内容（Day 2 ExportService 已对接）</li>
 * </ul>
 *
 * @author novel-generator
 * @since P3 Day 3 (2026-08-01)
 */
@Slf4j
@Service
public class NovelChapterGenerationService extends AbstractGenerationService<NovelChapterDO, ChapterGenReq, ChapterGenResp> {

    private final NovelChapterMapper chapterMapper;
    private final NovelChapterVersionMapper chapterVersionMapper;
    private final ChapterGenContextLoader contextLoader;

    /** 单次生成当前已生成的最大版本号（用于 version_tag 自增） */
    private static final String VERSION_TAG_PREFIX = "v";

    public NovelChapterGenerationService(
            com.zzdzz.ai.skill.engine.SkillEngine skillEngine,
            org.springframework.transaction.support.TransactionTemplate transactionTemplate,
            NovelChapterMapper chapterMapper,
            NovelChapterVersionMapper chapterVersionMapper,
            ChapterGenContextLoader contextLoader) {
        super(skillEngine, transactionTemplate);
        this.chapterMapper = chapterMapper;
        this.chapterVersionMapper = chapterVersionMapper;
        this.contextLoader = contextLoader;
    }

    /**
     * 业务方法：生成章节正文（同步阻塞，V1）。
     */
    public ChapterGenResp generateChapter(ChapterGenReq req) {
        long start = System.currentTimeMillis();
        ChapterGenResp resp = generate(req);
        long cost = System.currentTimeMillis() - start;
        return resp.toBuilder().costMillis(cost).build();
    }

    // ============================================================
    // AbstractGenerationService 实现
    // ============================================================

    @Override
    protected String getSkillCode() {
        // P4: 与 NovelConstants.SKILL_CHAPTER_GEN 对齐（init-90 seed 已更新）
        return NovelConstants.SKILL_CHAPTER_GEN;
    }

    @Override
    protected NovelChapterDO getEntityForUpdate(ChapterGenReq req) {
        return chapterMapper.selectById(req.getChapterId());
    }

    @Override
    protected SkillRequest buildSkillRequest(ChapterGenReq req, NovelChapterDO entity) {
        ChapterGenContext ctx = contextLoader.loadForChapter(entity.getId(), req.getUserInput());
        return SkillRequest.builder()
            .skillCode(getSkillCode())
            .userInput(req.getUserInput())
            .vars(toVarMap(ctx))
            .build();
    }

    @Override
    protected void handleSuccess(NovelChapterDO entity, SkillResponse skillResp) {
        String content = skillResp.getContent() == null ? "" : skillResp.getContent().trim();
        if (content.isEmpty()) {
            throw new IllegalStateException("AI 返回内容为空");
        }

        // 1. 创建新版本快照
        int nextTag = nextVersionTag(entity.getId());
        NovelChapterVersionDO version = new NovelChapterVersionDO();
        version.setChapterId(entity.getId());
        version.setProjectId(entity.getProjectId());
        version.setVersionTag(VERSION_TAG_PREFIX + nextTag);
        version.setContent(content);
        version.setWordCount(countWords(content));
        version.setIsUserEdited((short) 0);
        version.setModelCode(skillResp.getUsedModel());
        version.setStatus((short) NovelConstants.STATUS_GENERATED);
        chapterVersionMapper.insert(version);

        // 2. 更新 chapter 指向新版本
        entity.setCurrentVersionId(version.getId());
        entity.setCurrentVersionTag(version.getVersionTag());
        entity.setWordCount(version.getWordCount());
        entity.setErrorMessage(null);  // 清空旧错误
    }

    @Override
    protected ChapterGenResp buildResponse(NovelChapterDO entity, SkillResponse skillResp) {
        return ChapterGenResp.builder()
            .chapterId(entity.getId())
            .versionId(entity.getCurrentVersionId())
            .versionTag(entity.getCurrentVersionTag())
            .content(skillResp.getContent())
            .wordCount(entity.getWordCount())
            .status((int) NovelConstants.STATUS_GENERATED)
            .modelCode(skillResp.getUsedModel())
            .createTime(entity.getUpdateTime())
            .build();
    }

    @Override
    protected void setGeneratingStatus(NovelChapterDO entity) {
        entity.setStatus((short) NovelConstants.STATUS_GENERATING);
        entity.setErrorMessage(null);
    }

    @Override
    protected void setGeneratedStatus(NovelChapterDO entity) {
        entity.setStatus((short) NovelConstants.STATUS_GENERATED);
    }

    @Override
    protected void setFailedStatus(NovelChapterDO entity, String errorMessage) {
        entity.setStatus((short) NovelConstants.STATUS_GENERATION_FAILED);
        entity.setErrorMessage(errorMessage);
    }

    @Override
    protected ResultCode deriveNotFoundCode() {
        return ResultCode.NOVEL_CHAPTER_NOT_FOUND;
    }

    @Override
    protected ResultCode deriveGenerationFailedCode() {
        return ResultCode.NOVEL_CHAPTER_GENERATION_FAILED;
    }

    @Override
    protected void updateEntity(NovelChapterDO entity) {
        chapterMapper.updateById(entity);
    }

    // ============================================================
    // 私有辅助
    // ============================================================

    /**
     * 计算下一个版本号（如 v1 → v2）。
     * 同一章节多次生成时自增。
     */
    private int nextVersionTag(Long chapterId) {
        Integer maxTag = chapterVersionMapper.selectList(
            new com.baomidou.mybatisplus.core.conditions.query.QueryWrapper<NovelChapterVersionDO>()
                .eq("chapter_id", chapterId)
                .likeRight("version_tag", VERSION_TAG_PREFIX)
                .orderByDesc("version_tag")
                .last("LIMIT 1")
        ).stream()
            .findFirst()
            .map(v -> v.getVersionTag())
            .map(tag -> {
                try {
                    return Integer.parseInt(tag.substring(VERSION_TAG_PREFIX.length()));
                } catch (Exception e) {
                    return 0;
                }
            })
            .orElse(0);
        return maxTag + 1;
    }

    /**
     * 字数统计（按字符数，CJK 一个字 = 一个 char）。
     */
    private static int countWords(String content) {
        if (content == null || content.isEmpty()) return 0;
        return content.length();
    }

    /**
     * 把 ChapterGenContext 转成 SkillRequest 的 vars Map（仅 String 值）。
     */
    private static Map<String, String> toVarMap(ChapterGenContext ctx) {
        Map<String, String> vars = new HashMap<>();
        vars.put("projectTitle", ctx.getProjectTitle());
        vars.put("genre", ctx.getGenre());
        vars.put("projectDescription", ctx.getProjectDescription());
        vars.put("outlineTitle", ctx.getOutlineTitle());
        vars.put("outlineSummary", ctx.getOutlineSummary());
        vars.put("chapterNo", String.valueOf(ctx.getChapterNo()));
        vars.put("chapterTitle", ctx.getChapterTitle());
        vars.put("chapterSummary", ctx.getChapterSummary());
        vars.put("conflict", ctx.getConflict());
        vars.put("emotionArc", ctx.getEmotionArc());
        vars.put("keyScenes", ctx.getKeyScenes());
        vars.put("povCharacterName", ctx.getPovCharacterName());
        // P4 SPI L1: 4 层结构（替换旧 characters 字段）
        vars.put("activeCharacterProfiles", ctx.getActiveCharacterProfiles());
        // P4 SPI L2: 前 N 章摘要 + 前章末尾
        vars.put("previousChapterSummaries", ctx.getPreviousChapterSummaries());
        vars.put("previousChapterEnding", ctx.getPreviousChapterEnding());
        // P4 SPI L3: 全文宏观
        vars.put("macroContext", ctx.getMacroContext());
        // P4 D-6: 写作禁令硬约束
        vars.put("writingProhibitions", ctx.getWritingProhibitions());
        vars.put("prohibitionCount", String.valueOf(ctx.getProhibitionCount()));
        vars.put("userInput", ctx.getUserInput());
        vars.put("wordCountTarget", String.valueOf(ctx.getWordCountTarget()));
        vars.put("wordCountMin", String.valueOf(ctx.getWordCountMin()));
        return vars;
    }
}