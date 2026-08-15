package com.zzdzz.business.novel.service.generation;

import com.zzdzz.ai.skill.engine.SkillEngine;
import com.zzdzz.ai.skill.engine.SkillStreamObserver;
import com.zzdzz.ai.skill.model.SkillRequest;
import com.zzdzz.business.novel.api.dto.GenerationStreamReq;
import com.zzdzz.business.novel.common.NovelConstants;
import com.zzdzz.business.novel.persistence.entity.NovelChapterDO;
import com.zzdzz.business.novel.persistence.entity.NovelChapterOutlineDO;
import com.zzdzz.business.novel.persistence.entity.NovelChapterVersionDO;
import com.zzdzz.business.novel.persistence.entity.NovelMaterialDO;
import com.zzdzz.business.novel.persistence.entity.NovelOutlineDO;
import com.zzdzz.business.novel.persistence.mapper.NovelChapterMapper;
import com.zzdzz.business.novel.persistence.mapper.NovelChapterOutlineMapper;
import com.zzdzz.business.novel.persistence.mapper.NovelChapterVersionMapper;
import com.zzdzz.business.novel.persistence.mapper.NovelMaterialMapper;
import com.zzdzz.business.novel.persistence.mapper.NovelOutlineMapper;
import com.zzdzz.business.novel.service.MaterialRelationService;
import com.zzdzz.common.exception.BizException;
import com.zzdzz.common.result.ResultCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 流式生成统一服务（P4 D-14 / D-16 断点续传 + P5 P0 接力式生成链路）。
 *
 * <p>职责：
 * <ul>
 *   <li>统一封装 4 个生成类型（章节 / 细纲 / 大纲 / 素材）的流式入口</li>
 *   <li>在流式回调中推进状态机（0/5 → 1 → 2/5）</li>
 *   <li>完成后落库（章节多版本 / 细纲 / 大纲 / 素材）</li>
 *   <li><b>P4 D-16 断点续传</b>：客户端传 {@code accumulated} 时进入 prompt continuation 模式</li>
 *   <li><b>P5 P0 接力式生成链路</b>：大纲/细纲/章节生成完成时调用
 *       {@link MaterialRelationService#attachAllByProject} 自动挂载全部素材</li>
 * </ul>
 *
 * <h3>D-16 断点续传机制</h3>
 * <p>由于主流 LLM 不支持原生流式续传 token，本实现采用业界标准的 <b>prompt continuation</b>：
 * <ol>
 *   <li>客户端保存已生成内容到 localStorage</li>
 *   <li>SSE 异常中断后，客户端调 {@code /resume-stream} 携带 accumulated + resumeToken</li>
 *   <li>服务端把 accumulated 拼到 prompt 末尾："请从以下位置继续：..."</li>
 *   <li>LLM 在新请求中生成"accumulated 之后"的内容</li>
 *   <li>落库时合并 accumulated + 新生成内容</li>
 * </ol>
 *
 * <h3>P5 P0 接力式生成链路</h3>
 * <p>生成完成时自动挂载全部素材（用户后续可解挂）：
 * <ul>
 *   <li>大纲完成 → attachAllByProject(projectId, OUTLINE, outlineId)</li>
 *   <li>细纲完成 → attachAllByProject(projectId, CHAPTER_OUTLINE, chapterOutlineId)</li>
 *   <li>章节完成 → attachAllByProject(projectId, CHAPTER, chapterId)</li>
 *   <li>素材完成 → 不挂载（新素材无 target）</li>
 * </ul>
 *
 * @author novel-generator
 * @since P4 D-14（2026-08-05）/ D-16（2026-08-06）
 * @updated P5 P0（2026-08-12）接力式生成链路 - 自动挂载全部素材
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class StreamedGenerationService {

    private final SkillEngine skillEngine;

    @Autowired @Lazy private NovelChapterMapper chapterMapper;
    @Autowired @Lazy private NovelChapterVersionMapper chapterVersionMapper;
    @Autowired @Lazy private NovelChapterOutlineMapper chapterOutlineMapper;
    @Autowired @Lazy private NovelOutlineMapper outlineMapper;
    @Autowired @Lazy private NovelMaterialMapper materialMapper;
    // P5 P0：接力式生成链路 - 自动挂载素材
    @Autowired @Lazy private MaterialRelationService materialRelationService;

    // ─────────────────────────────────────────────────────────────
    // 公开 API
    // ─────────────────────────────────────────────────────────────

    public SseEmitter generate(GenerationStreamReq req) {
        return dispatch(req);
    }

    /** Resume 入口（语义化重命名，逻辑同 generate）。 */
    public SseEmitter resume(GenerationStreamReq req) {
        if (req.getAccumulated() == null || req.getAccumulated().isEmpty()) {
            throw new BizException(ResultCode.AI_INPUT_EMPTY,
                    "resume 必须携带 accumulated");
        }
        return dispatch(req);
    }

    private SseEmitter dispatch(GenerationStreamReq req) {
        if (req == null || req.getKind() == null || req.getSkillCode() == null) {
            throw new BizException(ResultCode.AI_INPUT_EMPTY, "kind / skillCode 不能为空");
        }
        SseEmitter emitter = SseStreamSupport.create();
        switch (req.getKind()) {
            case "chapter" -> generateChapterStreamed(req, emitter);
            case "chapter-outline" -> generateChapterOutlineStreamed(req, emitter);
            case "outline" -> generateOutlineStreamed(req, emitter);
            case "material" -> generateMaterialStreamed(req, emitter);
            default -> SseStreamSupport.sendError(emitter, "未知 kind: " + req.getKind());
        }
        return emitter;
    }

    // ─────────────────────────────────────────────────────────────
    // 4 个流式方法（支持续写 + 落库）
    // ─────────────────────────────────────────────────────────────

    private void generateChapterStreamed(GenerationStreamReq req, SseEmitter emitter) {
        NovelChapterDO chapter = chapterMapper.selectById(req.getTargetId());
        if (chapter == null) {
            SseStreamSupport.sendError(emitter, "章节不存在: " + req.getTargetId());
            return;
        }
        chapter.setStatus((short) 1);
        chapterMapper.updateById(chapter);

        String prior = priorOf(req);
        SkillRequest skillRequest = buildResumeAwareSkillRequest(req.getSkillCode(), req.getUserInput(), prior);

        skillEngine.invokeStreamed(skillRequest, new SkillStreamObserver() {
            @Override public void onDelta(String text, String accumulated) {
                sendResumeAwareDelta(emitter, prior, text, accumulated);
            }
            @Override public void onComplete(String finalContent, int promptTokens, int completionTokens) {
                try {
                    String fullContent = prior + finalContent;
                    Long versionId = persistChapter(chapter, fullContent);
                    // P5 P0：章节完成时自动挂载该项目全部素材（用户后续可解挂）
                    try {
                        materialRelationService.attachAllByProject(
                            chapter.getProjectId(), NovelConstants.TARGET_TYPE_CHAPTER, chapter.getId());
                    } catch (Exception relateEx) {
                        // 素材挂载是辅助链路，不应阻塞章节完成态的 commit
                        log.warn("[chapter-streamed] 自动挂载素材失败，已忽略（章节已生成）: {}", relateEx.getMessage());
                    }
                    Map<String, Object> meta = new LinkedHashMap<>();
                    meta.put("chars", fullContent.length());
                    meta.put("versionId", versionId);
                    meta.put("resumed", !prior.isEmpty());
                    meta.put("promptTokens", promptTokens);
                    meta.put("completionTokens", completionTokens);
                    SseStreamSupport.sendDone(emitter, chapter.getId(), meta);
                } catch (Exception e) {
                    // 落库失败（DB / Jackson 序列化等核心错误）→ markFailed
                    log.error("[chapter-streamed] 落库失败", e);
                    markFailed(chapter);
                    SseStreamSupport.sendError(emitter, "章节落库失败: " + e.getMessage());
                }
            }
            @Override public void onError(String message) {
                markFailed(chapter);
                SseStreamSupport.sendError(emitter, message);
            }
        });
    }

    private void generateChapterOutlineStreamed(GenerationStreamReq req, SseEmitter emitter) {
        NovelChapterOutlineDO outline = chapterOutlineMapper.selectById(req.getTargetId());
        if (outline == null) {
            SseStreamSupport.sendError(emitter, "细纲不存在: " + req.getTargetId());
            return;
        }
        outline.setStatus((short) 1);
        chapterOutlineMapper.updateById(outline);

        String prior = priorOf(req);
        SkillRequest skillRequest = buildResumeAwareSkillRequest(req.getSkillCode(), req.getUserInput(), prior);

        skillEngine.invokeStreamed(skillRequest, new SkillStreamObserver() {
            @Override public void onDelta(String text, String accumulated) {
                sendResumeAwareDelta(emitter, prior, text, accumulated);
            }
            @Override public void onComplete(String finalContent, int promptTokens, int completionTokens) {
                try {
                    String fullContent = prior + finalContent;
                    outline.setSummary(fullContent.length() > 500 ? fullContent.substring(0, 500) : fullContent);
                    outline.setStatus((short) 2);
                    chapterOutlineMapper.updateById(outline);
                    // P5 P0：细纲完成时自动挂载该项目全部素材（用户后续可解挂）
                    try {
                        materialRelationService.attachAllByProject(
                            outline.getProjectId(), NovelConstants.TARGET_TYPE_CHAPTER_OUTLINE, outline.getId());
                    } catch (Exception relateEx) {
                        log.warn("[chapter-outline-streamed] 自动挂载素材失败，已忽略（细纲已生成）: {}", relateEx.getMessage());
                    }
                    Map<String, Object> meta = Map.of("chars", fullContent.length(), "resumed", !prior.isEmpty());
                    SseStreamSupport.sendDone(emitter, outline.getId(), meta);
                } catch (Exception e) {
                    SseStreamSupport.sendError(emitter, "细纲落库失败: " + e.getMessage());
                }
            }
            @Override public void onError(String message) {
                outline.setStatus((short) 5);
                chapterOutlineMapper.updateById(outline);
                SseStreamSupport.sendError(emitter, message);
            }
        });
    }

    private void generateOutlineStreamed(GenerationStreamReq req, SseEmitter emitter) {
        NovelOutlineDO outline = outlineMapper.selectById(req.getTargetId());
        if (outline == null) {
            SseStreamSupport.sendError(emitter, "大纲不存在: " + req.getTargetId());
            return;
        }
        outline.setStatus((short) 1);
        outlineMapper.updateById(outline);

        String prior = priorOf(req);
        SkillRequest skillRequest = buildResumeAwareSkillRequest(req.getSkillCode(), req.getUserInput(), prior);

        skillEngine.invokeStreamed(skillRequest, new SkillStreamObserver() {
            @Override public void onDelta(String text, String accumulated) {
                sendResumeAwareDelta(emitter, prior, text, accumulated);
            }
            @Override public void onComplete(String finalContent, int promptTokens, int completionTokens) {
                try {
                    String fullContent = prior + finalContent;
                    outline.setSummary(fullContent.length() > 500 ? fullContent.substring(0, 500) : fullContent);
                    outline.setStatus((short) 2);
                    outlineMapper.updateById(outline);
                    // P5 P0：大纲完成时自动挂载该项目全部素材（用户后续可解挂）
                    materialRelationService.attachAllByProject(
                        outline.getProjectId(), NovelConstants.TARGET_TYPE_OUTLINE, outline.getId());
                    SseStreamSupport.sendDone(emitter, outline.getId(),
                            Map.of("chars", fullContent.length(), "resumed", !prior.isEmpty()));
                } catch (Exception e) {
                    SseStreamSupport.sendError(emitter, "大纲落库失败: " + e.getMessage());
                }
            }
            @Override public void onError(String message) {
                outline.setStatus((short) 5);
                outlineMapper.updateById(outline);
                SseStreamSupport.sendError(emitter, message);
            }
        });
    }

    private void generateMaterialStreamed(GenerationStreamReq req, SseEmitter emitter) {
        String category = (req.getExtra() != null && req.getExtra().get("category") != null)
                ? req.getExtra().get("category").toString() : "setting";
        boolean resume = req.getAccumulated() != null && !req.getAccumulated().isEmpty();
        Long materialId = req.getTargetId();

        NovelMaterialDO material;
        if (resume && materialId != null) {
            // resume：找已存在行
            material = materialMapper.selectById(materialId);
            if (material == null) {
                SseStreamSupport.sendError(emitter, "素材不存在: " + materialId);
                return;
            }
        } else {
            // 新建：创建空行
            material = new NovelMaterialDO();
            material.setProjectId(materialId == null ? 0L : materialId);
            material.setType(category);
            material.setStatus((short) 1);
            material.setCode("mat-" + System.currentTimeMillis());
            material.setTitle("AI 生成素材 · " + new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new java.util.Date()));
            materialMapper.insert(material);
        }
        material.setStatus((short) 1);
        materialMapper.updateById(material);

        String prior = priorOf(req);
        SkillRequest skillRequest = buildResumeAwareSkillRequest(req.getSkillCode(), req.getUserInput(), prior);

        skillEngine.invokeStreamed(skillRequest, new SkillStreamObserver() {
            @Override public void onDelta(String text, String accumulated) {
                sendResumeAwareDelta(emitter, prior, text, accumulated);
            }
            @Override public void onComplete(String finalContent, int promptTokens, int completionTokens) {
                try {
                    String fullContent = prior + finalContent;
                    material.setContent(fullContent);
                    material.setSummary(fullContent.length() > 100 ? fullContent.substring(0, 100) : fullContent);
                    material.setStatus((short) 2);
                    materialMapper.updateById(material);
                    SseStreamSupport.sendDone(emitter, material.getId(),
                            Map.of("chars", fullContent.length(), "resumed", resume));
                } catch (Exception e) {
                    material.setStatus((short) 5);
                    materialMapper.updateById(material);
                    SseStreamSupport.sendError(emitter, "素材落库失败: " + e.getMessage());
                }
            }
            @Override public void onError(String message) {
                material.setStatus((short) 5);
                materialMapper.updateById(material);
                SseStreamSupport.sendError(emitter, message);
            }
        });
    }

    // ─────────────────────────────────────────────────────────────
    // P4 D-16: 续传 helper
    // ─────────────────────────────────────────────────────────────

    /**
     * 从 req 中抽取"已生成内容"。resume 时非空。
     */
    private String priorOf(GenerationStreamReq req) {
        return req.getAccumulated() == null ? "" : req.getAccumulated();
    }

    /**
     * 构造 SkillRequest；resume 时在 userInput 末尾追加续写指令。
     */
    private SkillRequest buildResumeAwareSkillRequest(String skillCode, String userInput, String prior) {
        String effectiveInput = userInput == null ? "" : userInput;
        if (!prior.isEmpty()) {
            String tail = prior.length() > 800 ? prior.substring(prior.length() - 800) : prior;
            effectiveInput = effectiveInput
                    + "\n\n[续写指令 / Resume]\n"
                    + "之前已生成以下内容（末尾 800 字）：\n```\n" + tail + "\n```\n"
                    + "请从该位置继续生成后续部分，<b>不要</b>重复前面的内容。";
        }
        return SkillRequest.builder()
                .skillCode(skillCode)
                .userInput(effectiveInput)
                .build();
    }

    /**
     * 推送 delta 时把 prior 拼到 accumulated 字段（前端看到的就是完整已生成内容）。
     */
    private void sendResumeAwareDelta(SseEmitter emitter, String prior, String text, String accumulated) {
        if (prior.isEmpty()) {
            SseStreamSupport.sendDelta(emitter, text, accumulated);
        } else {
            SseStreamSupport.sendDelta(emitter, text, prior + accumulated);
        }
    }

    /**
     * 校验 resume token（防止越权 / 误用）。
     *
     * <p>客户端生成规则（与本方法一致即可）：
     * <pre>{@code
     * String token = sha256(targetId + ":" + skillCode + ":" + accumulated.length());
     * }</pre>
     */
    public boolean verifyResumeToken(GenerationStreamReq req) {
        if (req.getResumeToken() == null || req.getResumeToken().isEmpty()) return false;
        if (req.getAccumulated() == null) return false;
        String expected = computeResumeToken(req.getTargetId(), req.getSkillCode(),
                req.getAccumulated().length());
        return expected.equals(req.getResumeToken());
    }

    private String computeResumeToken(Long targetId, String skillCode, int len) {
        try {
            java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
            String raw = targetId + ":" + skillCode + ":" + len;
            byte[] hash = md.digest(raw.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : hash) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception e) {
            return "";
        }
    }

    // ─────────────────────────────────────────────────────────────
    // 落库 helper
    // ─────────────────────────────────────────────────────────────

    @Transactional
    public Long persistChapter(NovelChapterDO chapter, String fullContent) {
        NovelChapterVersionDO version = new NovelChapterVersionDO();
        version.setChapterId(chapter.getId());
        // P5 (2026-08-14) 修复：novel_chapter_version.project_id 是 NOT NULL 约束，
        // 必须从 chapter 冗余写入，否则落库报 DataIntegrityViolationException：
        //   "null value in column \"project_id\" of relation \"novel_chapter_version\""
        // 之前漏写导致 SSE 链路在 onComplete 落库失败时，handleAny 拿不到 SseEmitter，
        // 客户端永远拿不到错误事件（参考 P5 诊断笔记）。
        version.setProjectId(chapter.getProjectId());
        version.setContent(fullContent);
        version.setWordCount(fullContent.length());
        version.setVersionTag("v" + System.currentTimeMillis());
        version.setStatus((short) 2);
        version.setIsUserEdited((short) 0);
        chapterVersionMapper.insert(version);

        chapter.setCurrentVersionId(version.getId());
        chapter.setWordCount(fullContent.length());
        chapter.setStatus((short) 2);
        chapter.setCurrentVersionTag(version.getVersionTag());
        chapter.setContent(fullContent);
        // P0 关键修复 (2026-08-14): 流式生成成功时清空历史 errorMessage，
        // 避免 status=2 但 errorMessage='章节生成失败' 的脏数据状态。
        chapter.setErrorMessage("");
        chapterMapper.updateById(chapter);
        return version.getId();
    }

    private void markFailed(NovelChapterDO chapter) {
        try {
            // P5 P0 修复：仅当 chapter 仍在草稿(0) / 生成中(1) 时才覆盖为 5。
            // 否则在 onComplete 里 sendDone 抛 RuntimeException（无 handler 的测试场景常见），
            // 会把刚写入的 status=2 错误覆盖回 5，前端会显示「生成失败」。
            Short current = chapter.getStatus() == null ? NovelConstants.STATUS_DRAFT : chapter.getStatus();
            if (!current.equals(NovelConstants.STATUS_DRAFT) && !current.equals(NovelConstants.STATUS_GENERATING)) {
                log.debug("[chapter-streamed] skip markFailed, chapter 已进入成功态 status={}", current);
                return;
            }
            chapter.setStatus(NovelConstants.STATUS_GENERATION_FAILED);
            chapter.setErrorMessage("章节生成失败");
            chapterMapper.updateById(chapter);
        } catch (Exception e) {
            log.warn("[chapter-streamed] markFailed 异常已忽略: {}", e.getMessage());
        }
    }
}