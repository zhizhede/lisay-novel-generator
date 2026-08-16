package com.zzdzz.business.novel.service.generation;

import com.zzdzz.ai.skill.engine.SkillEngine;
import com.zzdzz.ai.skill.engine.SkillStreamObserver;
import com.zzdzz.ai.skill.model.SkillRequest;
import com.zzdzz.business.novel.api.dto.GenerationStreamReq;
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
import com.zzdzz.common.context.UserContext;
import com.zzdzz.common.exception.BizException;
import com.zzdzz.common.persistence.entity.BaseAuditEntity;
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
 * 流式生成统一服务（P4 D-14 / D-16 断点续传）。
 *
 * <p>职责：
 * <ul>
 *   <li>统一封装 4 个生成类型（章节 / 细纲 / 大纲 / 素材）的流式入口</li>
 *   <li>在流式回调中推进状态机（0/5 → 1 → 2/5）</li>
 *   <li>完成后落库（章节多版本 / 细纲 / 大纲 / 素材）</li>
 *   <li><b>P4 D-16 断点续传</b>：客户端传 {@code accumulated} 时进入 prompt continuation 模式</li>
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
 * @author novel-generator
 * @since P4 D-14（2026-08-05）/ D-16（2026-08-06）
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

    /**
     * 归属校验（防越权）：client 用户只能操作自己创建的实体，admin（权限全开）跳过。
     *
     * <p>背景：生成链路此前用 {@code selectById} 直接加载实体，<b>不校验
     * {@code createdBy}</b>，导致用户 A 传用户 B 的 targetId 即可覆盖 B 的小说内容
     * （与 CRUD 链路的 {@code getByCreator} 校验不一致，属高危越权）。
     *
     * <p>校验失败时向 emitter 推送 error 事件并返回 {@code false}，调用方直接 return。
     *
     * @param entity       已加载的实体（含 {@code createdBy}）
     * @param emitter      SSE 通道
     * @param accessDenied 无权限时使用的业务错误码
     * @return true=通过；false=已推送 error 事件，调用方应直接 return
     */
    private boolean assertOwnership(BaseAuditEntity entity, SseEmitter emitter, ResultCode accessDenied) {
        Long userId = UserContext.getUserId();
        if (userId != null && !UserContext.isAdmin()
                && (entity.getCreatedBy() == null || !userId.equals(entity.getCreatedBy()))) {
            SseStreamSupport.sendError(emitter, accessDenied.getCode() + " " + accessDenied.getMessage());
            return false;
        }
        return true;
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
        if (!assertOwnership(chapter, emitter, ResultCode.NOVEL_CHAPTER_ACCESS_DENIED)) return;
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
                    Map<String, Object> meta = new LinkedHashMap<>();
                    meta.put("chars", fullContent.length());
                    meta.put("versionId", versionId);
                    meta.put("resumed", !prior.isEmpty());
                    meta.put("promptTokens", promptTokens);
                    meta.put("completionTokens", completionTokens);
                    SseStreamSupport.sendDone(emitter, chapter.getId(), meta);
                } catch (Exception e) {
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
        if (!assertOwnership(outline, emitter, ResultCode.NOVEL_CHAPTER_OUTLINE_ACCESS_DENIED)) return;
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
        if (!assertOwnership(outline, emitter, ResultCode.NOVEL_OUTLINE_ACCESS_DENIED)) return;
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
            if (!assertOwnership(material, emitter, ResultCode.NOVEL_MATERIAL_ACCESS_DENIED)) return;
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
        chapterMapper.updateById(chapter);
        return version.getId();
    }

    private void markFailed(NovelChapterDO chapter) {
        try {
            chapter.setStatus((short) 5);
            chapterMapper.updateById(chapter);
        } catch (Exception e) {
            log.warn("[chapter-streamed] markFailed 异常已忽略: {}", e.getMessage());
        }
    }
}