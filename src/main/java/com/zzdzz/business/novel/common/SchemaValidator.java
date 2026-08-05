package com.zzdzz.business.novel.common;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.networknt.schema.JsonSchema;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.ValidationMessage;
import com.zzdzz.common.exception.BizException;
import com.zzdzz.common.result.ResultCode;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * ajv JSON Schema 严格校验器（P4 D-9）。
 *
 * <p>设计文档：[`docs/plans/p4-character-template-design.md`](../../../../../../../docs/plans/p4-character-template-design.md)
 *
 * <p><b>职责</b>：作为外部契约层校验（AI 输出、Skill vars 等），与 {@link CharacterProfileValidator}
 * （Java DTO 内嵌注解校验）并存。
 *
 * <p><b>校验时机</b>：
 * <ol>
 *   <li>每层生成完后，校验该层 JSON（不通过则记入 failedLayers）</li>
 *   <li>5 层全部完成后，整体校验完整 profile</li>
 * </ol>
 *
 * <p><b>支持模板</b>：FULL / SIMPLE / LITE 三级。{@code JsonSchemaFactory} 由 {@link SchemaValidatorConfig} 提供。
 *
 * @author P4-novel-team
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SchemaValidator {

    /** Schema 资源路径 */
    private static final String SCHEMA_BASE = "schema/character-profile/";

    /** 模板级别到 Schema 文件名映射（含每层独立 schema） */
    private static final Map<String, String> SCHEMA_FILES = Map.of(
            "FULL", "v1-full.json",
            "SIMPLE", "v1-simple.json",
            "LITE", "v1-lite.json",
            "LAYER1", "v1-layer1.json",
            "LAYER2", "v1-layer2.json",
            "LAYER3", "v1-layer3.json",
            "LAYER4", "v1-layer4.json",
            "LAYER5", "v1-layer5.json"
    );

    private final ObjectMapper objectMapper;
    private final JsonSchemaFactory schemaFactory;
    private final Map<String, JsonSchema> schemaCache = new ConcurrentHashMap<>();

    /**
     * 启动时预加载所有 Schema。
     */
    @PostConstruct
    public void warmup() {
        SCHEMA_FILES.keySet().forEach(this::loadSchema);
        log.info("[SchemaValidator] 预加载 Schema 完成: {}", SCHEMA_FILES.keySet());
    }

    /**
     * 校验指定模板级别的 JSON。
     *
     * @param templateLevel FULL / SIMPLE / LITE
     * @param jsonText      待校验 JSON 文本
     * @throws BizException 当校验失败时（code = NOVEL_CHARACTER_PROFILE_INVALID）
     */
    public void validate(String templateLevel, String jsonText) {
        List<String> violations = collectViolations(templateLevel, jsonText);
        if (!violations.isEmpty()) {
            String msg = "Schema 校验失败 [" + templateLevel + "] violations=" + violations.size()
                    + "; first=" + violations.get(0);
            log.warn("[SchemaValidator] {}", msg);
            throw new BizException(ResultCode.NOVEL_CHARACTER_PROFILE_INVALID, msg);
        }
    }

    /**
     * 收集 violations 但不抛异常（用于 partialResult 场景）。
     *
     * @param templateLevel FULL / SIMPLE / LITE
     * @param jsonText      待校验 JSON 文本
     * @return violations 列表（空表示通过）
     */
    public List<String> collectViolations(String templateLevel, String jsonText) {
        JsonSchema schema = schemaCache.get(templateLevel.toUpperCase());
        if (schema == null) {
            throw new BizException(ResultCode.NOVEL_CHARACTER_PROFILE_INVALID,
                    "未注册的 Schema 模板级别: " + templateLevel);
        }
        try {
            JsonNode node = objectMapper.readTree(jsonText);
            Set<ValidationMessage> errors = schema.validate(node);
            if (errors.isEmpty()) {
                return Collections.emptyList();
            }
            List<String> result = new ArrayList<>(errors.size());
            errors.forEach(m -> result.add(formatMessage(m)));
            return result;
        } catch (IOException e) {
            return List.of("JSON 解析失败: " + e.getMessage());
        }
    }

    /**
     * 加载指定 Schema 到缓存。
     */
    private JsonSchema loadSchema(String templateLevel) {
        return schemaCache.computeIfAbsent(templateLevel, this::doLoadSchema);
    }

    private JsonSchema doLoadSchema(String templateLevel) {
        String fileName = SCHEMA_FILES.get(templateLevel);
        if (fileName == null) {
            throw new BizException(ResultCode.NOVEL_CHARACTER_PROFILE_INVALID,
                    "未注册的 Schema 模板级别: " + templateLevel);
        }
        String path = SCHEMA_BASE + fileName;
        try (InputStream is = new ClassPathResource(path).getInputStream()) {
            JsonSchema schema = schemaFactory.getSchema(is);
            log.info("[SchemaValidator] 加载 Schema: {} -> {}", templateLevel, path);
            return schema;
        } catch (IOException e) {
            throw new BizException(ResultCode.NOVEL_CHARACTER_PROFILE_INVALID,
                    "Schema 加载失败: " + path + " (" + e.getMessage() + ")");
        }
    }

    private String formatMessage(ValidationMessage m) {
        String code = m.getCode();
        String type = m.getType();
        String detail = m.getMessage();
        if (code != null) {
            return "[" + code + "/" + type + "] " + detail;
        }
        return detail;
    }
}