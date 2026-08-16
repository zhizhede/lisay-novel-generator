package com.zzdzz.business.novel.api.controller;

import com.zzdzz.ai.skill.engine.SkillEngine;
import com.zzdzz.ai.skill.engine.SkillStreamObserver;
import com.zzdzz.ai.skill.model.SkillRequest;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zzdzz.business.novel.api.form.CharacterProfileStreamRequest;
import com.zzdzz.business.novel.api.vo.CharacterProfileStreamResult;
import com.zzdzz.business.novel.common.SchemaValidator;
import com.zzdzz.common.context.UserContext;
import com.zzdzz.common.web.BaseController;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 角色档案流式生成 Controller（P4 D-10 SSE + D-15 token 级流式）。
 *
 * <p>路径：{@code POST /api/client/novel/character-profile/generate-stream}
 *
 * <h3>P4 D-15 改造要点</h3>
 * <ul>
 *   <li><b>旧</b>（D-10）：每层调 {@code skillEngine.invoke()} 同步等完整响应，再推 layer_done</li>
 *   <li><b>新</b>（D-15）：每层调 {@code skillEngine.invokeStreamed()} → 复用统一
 *       {@code LlmClient.streamChat} → 每 token 增量推 {@code delta} SSE 事件</li>
 *   <li>5 层顺序生成语义不变：下一层依赖上一层的输出（{@code contextLayers}）
 *       —— 用 {@link CountDownLatch} 阻塞等每层 onComplete 再启动下一层</li>
 * </ul>
 *
 * <p>SSE 事件类型：
 * <ul>
 *   <li>{@code event=layer_start}  - 第 N 层开始</li>
 *   <li>{@code event=delta}        - 第 N 层 token 增量（payload: {layer, text, accumulated}）</li>
 *   <li>{@code event=layer_done}   - 第 N 层完成（含 JSON）</li>
 *   <li>{@code event=layer_failed} - 第 N 层失败（含 violations 或 error）</li>
 *   <li>{@code event=done}         - 全部完成（COMPLETE/PARTIAL/FAILED）</li>
 * </ul>
 *
 * <p>支持断点续传（每个层独立事务，D-13）。失败时返回部分生成结果。
 */
@Slf4j
@RestController
@RequestMapping("/api/client/novel/character-profile")
@RequiredArgsConstructor
public class CharacterProfileStreamController extends BaseController {

    private static final long SSE_TIMEOUT_MS = 5 * 60_000L;

    /** 每层 SSE 等待 LLM 流式完成的最大时长（5 分钟，与 SSE 超时一致）。 */
    private static final long LAYER_LATCH_TIMEOUT_MS = 5 * 60_000L;

    private static final String[] LAYER_SKILL_CODES = {
            "character.profile.generate.layer1.v1",
            "character.profile.generate.layer2.v1",
            "character.profile.generate.layer3.v1",
            "character.profile.generate.layer4.v1",
            "character.profile.generate.layer5.v1"
    };

    private static final String[] LAYER_OUTPUT_KEYS = {
            "external_impression",
            "inner_core",
            "behavior_rules",
            "writing_prohibitions",
            "acceptance_criteria"
    };

    /** 每层对应的 Schema 模板级别（每层独立校验） */
    private static final String[] LAYER_SCHEMA_LEVELS = {
            "LAYER1", "LAYER2", "LAYER3", "LAYER4", "LAYER5"
    };

    private final SkillEngine skillEngine;
    private final SchemaValidator schemaValidator;
    private final ObjectMapper objectMapper;

    @PostMapping(value = "/generate-stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter generateStream(@Valid @RequestBody CharacterProfileStreamRequest req) {
        SseEmitter emitter = new SseEmitter(SSE_TIMEOUT_MS);
        new Thread(() -> doGenerateStream(emitter, req), "character-profile-stream").start();
        return emitter;
    }

    private void doGenerateStream(SseEmitter emitter, CharacterProfileStreamRequest req) {
        CharacterProfileStreamResult result = CharacterProfileStreamResult.builder().build();
        Map<String, String> contextLayers = new LinkedHashMap<>();
        String concept = req.getCharacterConcept();

        try {
            for (int i = 0; i < LAYER_SKILL_CODES.length; i++) {
                int layerNo = i + 1;
                String skillCode = LAYER_SKILL_CODES[i];
                String outputKey = LAYER_OUTPUT_KEYS[i];
                String schemaLevel = LAYER_SCHEMA_LEVELS[i];

                send(emitter, "layer_start", Map.of(
                        "layer", layerNo,
                        "skillCode", skillCode,
                        "outputKey", outputKey));

                // P4 D-15: invokeStreamed 是异步回调，需要阻塞等本层完成才能启动下一层
                // （下一层的 contextLayers 依赖本层输出）
                CountDownLatch latch = new CountDownLatch(1);
                AtomicReference<String> finalJsonRef = new AtomicReference<>();
                AtomicReference<String> finalRawRef = new AtomicReference<>();
                AtomicReference<String> errorRef = new AtomicReference<>();
                AtomicReference<Integer> promptTokRef = new AtomicReference<>(0);
                AtomicReference<Integer> completionTokRef = new AtomicReference<>(0);

                SkillRequest skillReq = SkillRequest.builder()
                        .skillCode(skillCode)
                        .userInput(concept)
                        .vars(buildVars(req, contextLayers))
                        .userId(safeGet(UserContext::getUserId))
                        .userType(safeGet(UserContext::getUserType))
                        .build();

                skillEngine.invokeStreamed(skillReq, new SkillStreamObserver() {
                    @Override
                    public void onDelta(String text, String accumulated) {
                        // 每 token 增量推 delta 事件（D-15 新增）
                        send(emitter, "delta", Map.of(
                                "layer", layerNo,
                                "text", text == null ? "" : text,
                                "accumulated", accumulated == null ? "" : accumulated));
                    }

                    @Override
                    public void onComplete(String finalContent, int promptTokens, int completionTokens) {
                        finalRawRef.set(finalContent);
                        promptTokRef.set(promptTokens);
                        completionTokRef.set(completionTokens);
                        // 剥掉 thinking 模式与 markdown 围栏
                        finalJsonRef.set(stripThinkingAndFences(finalContent));
                        latch.countDown();
                    }

                    @Override
                    public void onError(String message) {
                        errorRef.set(message);
                        latch.countDown();
                    }
                });

                boolean finished = latch.await(LAYER_LATCH_TIMEOUT_MS, TimeUnit.MILLISECONDS);
                if (!finished) {
                    log.warn("[Stream] Layer {} ({}) latch 超时", layerNo, skillCode);
                    result.getFailedLayers().add(CharacterProfileStreamResult.FailedLayer.builder()
                            .layerNo(layerNo)
                            .layerCode(skillCode)
                            .errorMessage("Layer LLM 流式生成超时（" + LAYER_LATCH_TIMEOUT_MS + "ms）")
                            .build());
                    send(emitter, "layer_failed", Map.of(
                            "layer", layerNo,
                            "skillCode", skillCode,
                            "error", "timeout"));
                    continue;
                }

                // 异常分支
                if (errorRef.get() != null) {
                    String errMsg = errorRef.get();
                    log.error("[Stream] Layer {} ({}) 失败: {}", layerNo, skillCode, errMsg);
                    result.getFailedLayers().add(CharacterProfileStreamResult.FailedLayer.builder()
                            .layerNo(layerNo)
                            .layerCode(skillCode)
                            .errorMessage(errMsg)
                            .build());
                    send(emitter, "layer_failed", Map.of(
                            "layer", layerNo,
                            "skillCode", skillCode,
                            "error", errMsg));
                    continue;
                }

                // Schema 校验
                String aiJson = finalJsonRef.get();
                List<String> violations = schemaValidator.collectViolations(schemaLevel, aiJson);
                if (!violations.isEmpty()) {
                    String head = aiJson != null && aiJson.length() > 300 ? aiJson.substring(0, 300) + "..." : aiJson;
                    log.warn("[Stream] Layer {} 校验失败, raw head={}", layerNo, head);
                    result.getFailedLayers().add(CharacterProfileStreamResult.FailedLayer.builder()
                            .layerNo(layerNo)
                            .layerCode(skillCode)
                            .errorMessage("Schema validation failed")
                            .violations(violations)
                            .build());
                    send(emitter, "layer_failed", Map.of(
                            "layer", layerNo,
                            "skillCode", skillCode,
                            "violations", violations));
                    continue;
                }

                // 成功：本层进入 contextLayers，下一层可见
                result.getGeneratedLayers().put(layerNo, aiJson);
                contextLayers.put(outputKey, aiJson);

                send(emitter, "layer_done", Map.of(
                        "layer", layerNo,
                        "skillCode", skillCode,
                        "json", aiJson,
                        "promptTokens", promptTokRef.get(),
                        "completionTokens", completionTokRef.get()));

            } // end for 5 layers

            int totalLayers = LAYER_SKILL_CODES.length;
            int generatedCount = result.getGeneratedLayers().size();
            if (generatedCount == totalLayers) {
                result.setStatus(CharacterProfileStreamResult.Status.COMPLETE);
            } else if (generatedCount > 0) {
                result.setStatus(CharacterProfileStreamResult.Status.PARTIAL);
            } else {
                result.setStatus(CharacterProfileStreamResult.Status.FAILED);
            }

            send(emitter, "done", Map.of(
                    "status", result.getStatus().name(),
                    "generatedCount", generatedCount,
                    "totalLayers", totalLayers,
                    "failedCount", result.getFailedLayers().size()));
            emitter.complete();

        } catch (InterruptedException ie) {
            log.error("[Stream] 主线程被中断", ie);
            Thread.currentThread().interrupt();
            try { emitter.completeWithError(ie); } catch (Exception ignored) {}
        } catch (Exception e) {
            log.error("[Stream] SSE 推送失败", e);
            try { emitter.completeWithError(e); } catch (Exception ignored) {}
        }
    }

    private Map<String, String> buildVars(CharacterProfileStreamRequest req, Map<String, String> contextLayers) {
        Map<String, String> vars = new LinkedHashMap<>();
        vars.put("characterConcept", req.getCharacterConcept());
        vars.put("blankPermission", req.getBlankPermission());
        vars.put("coreType", req.getCoreType());
        vars.put("level", req.getLevel());
        vars.put("workOrigin", req.getWorkOrigin());
        try {
            String raw = objectMapper.writeValueAsString(contextLayers);
            // SkillEngine vars 单值上限 2000。每层摘要到 ≤ 500 字符防止注入失败
            if (raw.length() > 2000) {
                StringBuilder sb = new StringBuilder("{");
                boolean first = true;
                for (var entry : contextLayers.entrySet()) {
                    if (!first) sb.append(",");
                    first = false;
                    String val = String.valueOf(entry.getValue());
                    if (val.length() > 500) val = val.substring(0, 500) + "...(省略)";
                    sb.append("\"").append(entry.getKey()).append("\":").append(val);
                }
                sb.append("}");
                vars.put("context_layers", sb.toString());
            } else {
                vars.put("context_layers", raw);
            }
        } catch (Exception e) {
            vars.put("context_layers", "{}");
        }
        return vars;
    }

    /**
     * 自定义事件名推送（不抛 IOException，避免异步线程被打断导致整个流异常终止）。
     */
    private void send(SseEmitter emitter, String eventName, Object data) {
        try {
            // P4 D-14 真数据 E2E 修复：data 改成 JSON 字符串 + APPLICATION_JSON，
            // 避免 Spring 找 LinkedHashMap converter 失败导致整个 SSE 流崩
            String payload = (data instanceof String) ? (String) data
                    : objectMapper.writeValueAsString(data);
            emitter.send(SseEmitter.event()
                    .name(eventName)
                    .id(String.valueOf(System.nanoTime()))
                    .data(payload, org.springframework.http.MediaType.APPLICATION_JSON));
        } catch (Exception e) {
            log.warn("[Stream] send({}) 失败: {}", eventName, e.toString());
        }
    }

    /**
     * 剥掉 MiniMax thinking 模式 (<think>...</think>) 与 markdown ```json 围栏。
     * 提取首个平衡的 JSON 对象。
     */
    static String stripThinkingAndFences(String raw) {
        if (raw == null) return "";
        String s = raw.trim();
        // 1) 去掉 <think>...</think> 整段（含多行）
        s = s.replaceAll("(?s)<think>.*?</think>", "").trim();
        // 2) 去掉 markdown ```json ... ``` 围栏
        s = s.replaceAll("(?s)^```(?:json)?\\s*", "").trim();
        s = s.replaceAll("(?s)\\s*```$", "").trim();
        // 3) 提取首个平衡 JSON 对象（防 LLM 在 JSON 后追加解释文字）
        int start = s.indexOf('{');
        if (start < 0) return s;
        int depth = 0;
        boolean inStr = false;
        for (int i = start; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\' && inStr) { i++; continue; }
            if (c == '"') inStr = !inStr;
            if (!inStr) {
                if (c == '{') depth++;
                else if (c == '}') {
                    depth--;
                    if (depth == 0) return s.substring(start, i + 1);
                }
            }
        }
        return s.substring(start);
    }

    private <T> T safeGet(java.util.function.Supplier<T> supplier) {
        try {
            return supplier.get();
        } catch (Exception ignore) {
            return null;
        }
    }
}