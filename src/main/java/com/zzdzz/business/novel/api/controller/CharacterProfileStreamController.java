package com.zzdzz.business.novel.api.controller;

import com.zzdzz.ai.skill.engine.SkillEngine;
import com.zzdzz.ai.skill.model.SkillRequest;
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

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
/**
 * 角色档案流式生成 Controller（P4 D-10 SSE）。
 *
 * <p>路径：{@code POST /api/client/novel/character-profile/generate-stream}
 *
 * <p>5 层 Skill 顺序生成（D-11），每层完成后通过 SSE 推送事件：
 * <ul>
 *   <li>{@code event=layer_start} - 第 N 层开始</li>
 *   <li>{@code event=layer_done} - 第 N 层完成（含 JSON）</li>
 *   <li>{@code event=layer_failed} - 第 N 层失败（含 violations）</li>
 *   <li>{@code event=done} - 全部完成（COMPLETE/PARTIAL/FAILED）</li>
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

                send(emitter, "layer_start", Map.of(
                        "layerNo", layerNo,
                        "skillCode", skillCode,
                        "outputKey", outputKey));

                try {
                    SkillRequest skillReq = SkillRequest.builder()
                            .skillCode(skillCode)
                            .userInput(concept)
                            .vars(buildVars(req, contextLayers))
                            .userId(safeGet(UserContext::getUserId))
                            .userType(safeGet(UserContext::getUserType))
                            .build();

                    String aiJson = skillEngine.invoke(skillReq).getContent();
                    // P4 适配: 剥掉 MiniMax thinking 模式输出 (<think>...</think>) 与 markdown 围栏
                    aiJson = stripThinkingAndFences(aiJson);

                    // 每层用对应的子 schema 校验（不是 FULL 全量 schema）
                    String schemaLevel = LAYER_SCHEMA_LEVELS[i];
                    List<String> violations = schemaValidator.collectViolations(schemaLevel, aiJson);
                    if (!violations.isEmpty()) {
                        // 调试：把 raw response 前 300 字符加入 violations 方便排查
                        String head = aiJson.length() > 300 ? aiJson.substring(0, 300) + "..." : aiJson;
                        log.warn("[Stream] Layer {} 校验失败, raw head={}", layerNo, head);
                        result.getFailedLayers().add(CharacterProfileStreamResult.FailedLayer.builder()
                                .layerNo(layerNo)
                                .layerCode(skillCode)
                                .errorMessage("Schema validation failed")
                                .violations(violations)
                                .build());
                        send(emitter, "layer_failed", Map.of(
                                "layerNo", layerNo,
                                "skillCode", skillCode,
                                "violations", violations));
                        continue;
                    }

                    result.getGeneratedLayers().put(layerNo, aiJson);
                    contextLayers.put(outputKey, aiJson);

                    send(emitter, "layer_done", Map.of(
                            "layerNo", layerNo,
                            "skillCode", skillCode,
                            "json", aiJson));

                } catch (Exception e) {
                    log.error("[Stream] Layer {} ({}) 失败", layerNo, skillCode, e);
                    result.getFailedLayers().add(CharacterProfileStreamResult.FailedLayer.builder()
                            .layerNo(layerNo)
                            .layerCode(skillCode)
                            .errorMessage(e.getMessage())
                            .build());
                    send(emitter, "layer_failed", Map.of(
                            "layerNo", layerNo,
                            "skillCode", skillCode,
                            "error", e.getMessage()));
                }
            }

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

        } catch (IOException e) {
            log.error("[Stream] SSE 推送失败", e);
            emitter.completeWithError(e);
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
            String raw = new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(contextLayers);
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

    private void send(SseEmitter emitter, String eventName, Object data) throws IOException {
        emitter.send(SseEmitter.event().name(eventName).data(data));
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