package com.zzdzz.business.novel.service.generation;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.module.paramnames.ParameterNamesModule;
import com.zzdzz.business.novel.api.dto.CharacterProfile;
import com.zzdzz.business.novel.common.NovelConstants;
import com.zzdzz.business.novel.persistence.entity.NovelMaterialDO;
import com.zzdzz.business.novel.service.MaterialRelationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 素材上下文渲染器（SPI L4 · P0 业务侧）。
 *
 * <p>详见 init-202-material-relation-tables.sql。
 *
 * <p><b>渲染策略</b>（来自需求确认）：
 * <ul>
 *   <li><b>CHARACTER 类型</b>：复用 4 层结构卡（CharacterProfile 元数据 + 外人印象 + 真实底色 + 行为规则 + 细节素材库）</li>
 *   <li><b>其他类型</b>（SCENE/WORLDVIEW/ITEM/FORESHADOW/EVENT/LOCATION/...）：渲染 "标题 + summary(100 字) + content(500 字截断)"</li>
 *   <li><b>排序</b>：按 NovelConstants.MATERIAL_TYPE_PRIORITY_* 降序</li>
 *   <li><b>截断</b>：前 MATERIALS_TOP_N=10 条</li>
 *   <li><b>总字数</b>：控制在 2000 字以内（500 token × 4 字符/token ≈ 2000 字）</li>
 * </ul>
 *
 * <p><b>调用入口</b>：{@link ChapterGenContextLoader#loadForChapter} 在 L1/L2/L3 加载完毕后，调用
 * {@link MaterialRelationService#listForChapterWithInheritance} 拉素材，再调用本类
 * {@link #renderForChapter(Long)} 渲染成字符串，注入到 {@link ChapterGenContext#materials}。
 *
 * <p><b>4 层结构卡渲染</b>：CHARACTER 类型从 material.payload JSONB 字段反序列化
 * {@link CharacterProfile}，按"元数据 + 外人印象 + 真实底色 + 行为规则 + 细节素材库 + 写作禁令"6 段拼接。
 * 若 payload 解析失败（兼容 P3 旧数据），退化到 summary + content。
 *
 * @author novel-generator
 * @since P5 P0 (2026-08-12)
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class MaterialContextRenderer {

    private final MaterialRelationService materialRelationService;
    private final ObjectMapper objectMapper;

    /**
     * CharacterProfile 反序列化专用 mapper（独立于 Spring 注入的 ObjectMapper）。
     *
     * <p>使用 {@link ParameterNamesModule} 才能正确反序列化 Lombok {@code @Value @Builder}
     * 生成的 final 字段（默认 ObjectMapper 不会自动注册）。
     *
     * <p>独立 mapper 的好处：
     * <ul>
     *   <li>不依赖 Spring 自动配置（测试环境构造时也能正常工作）</li>
     *   <li>关闭未知属性报错（payload 字段变化时不抛异常）</li>
     * </ul>
     */
    private static final ObjectMapper CHARACTER_PAYLOAD_MAPPER = new ObjectMapper()
        .registerModule(new ParameterNamesModule())
        .configure(com.fasterxml.jackson.databind.DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false)
        .configure(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS, false);

    // === 渲染配置常量 ===
    /** CHARACTER 4 层结构卡硬上限（字符数） */
    private static final int CHAR_PROFILE_MAX_CHARS = NovelConstants.MATERIAL_CHAR_CARD_CHARS;

    /** 其他类型 summary 上限（字符数） */
    private static final int OTHER_SUMMARY_MAX_CHARS = NovelConstants.MATERIAL_OTHER_SUMMARY_CHARS;

    /** 其他类型 content 截断上限（字符数） */
    private static final int OTHER_CONTENT_MAX_CHARS = NovelConstants.MATERIAL_OTHER_CONTENT_CHARS;

    /** SPI L4 总字数硬上限（≈ 500 token） */
    private static final int TOTAL_MAX_CHARS = NovelConstants.SPI_L4_MATERIAL_BUDGET * 4;

    /**
     * 渲染某章节的全部素材上下文（SPI L4）。
     *
     * <p>调用 {@link MaterialRelationService#listForChapterWithInheritance} 拉取"直接挂载 +
     * 沿细纲继承 + 沿大纲继承"的素材，按类型优先级排序，渲染成 Markdown 字符串。
     *
     * @param chapterId 章节 id
     * @return 渲染后的 Markdown 字符串（如无素材返回空串，由调用方注入兜底文案）
     */
    public String renderForChapter(Long chapterId) {
        if (chapterId == null) return "";
        List<NovelMaterialDO> materials = materialRelationService.listForChapterWithInheritance(chapterId);
        return render(materials);
    }

    /**
     * 渲染素材列表为 Markdown（供测试和复用）。
     *
     * @param materials 素材列表（已按类型优先级排序）
     * @return Markdown 字符串
     */
    public String render(List<NovelMaterialDO> materials) {
        if (materials == null || materials.isEmpty()) return "";

        // 1. 截断到 TOP_N
        List<NovelMaterialDO> top = materials.size() > NovelConstants.MATERIALS_TOP_N
            ? materials.subList(0, NovelConstants.MATERIALS_TOP_N)
            : materials;

        // 2. 按类型分流渲染
        List<String> blocks = new ArrayList<>(top.size());
        int currentTotalChars = 0;
        for (NovelMaterialDO m : top) {
            if (currentTotalChars >= TOTAL_MAX_CHARS) {
                log.debug("[SPI L4] 已达总字数上限 {} 字，剩余 {} 条素材不再渲染",
                    TOTAL_MAX_CHARS, top.size() - blocks.size());
                break;
            }

            String block = "CHARACTER".equalsIgnoreCase(m.getType())
                ? renderCharacterCard(m)
                : renderSummary(m);

            // 单条限长
            if (block.length() > CHAR_PROFILE_MAX_CHARS) {
                block = block.substring(0, CHAR_PROFILE_MAX_CHARS) + "……";
            }

            blocks.add(block);
            currentTotalChars += block.length();
        }

        return String.join("\n\n---\n\n", blocks);
    }

    // ============================================================
    // 私有方法
    // ============================================================

    /**
     * CHARACTER 类型：渲染 4 层结构卡（复用 CharacterProfile 字段）。
     */
    private String renderCharacterCard(NovelMaterialDO m) {
        StringBuilder sb = new StringBuilder();
        sb.append("### [角色] ").append(safe(m.getTitle())).append("\n");

        if (m.getCode() != null && !m.getCode().isBlank()) {
            sb.append("- code: ").append(m.getCode()).append("\n");
        }

        // 4 层结构（从 payload 反序列化）
        CharacterProfile profile = parseProfile(m.getPayload());
        if (profile != null) {
            appendCharacterProfile(sb, profile);
        } else {
            // payload 缺失或解析失败：退化到 summary + content
            log.debug("[SPI L4] 角色 {} payload 解析失败，降级到 summary+content", m.getId());
            appendFallback(sb, m);
        }
        return sb.toString().trim();
    }

    /**
     * 非 CHARACTER 类型：渲染"标题 + summary(100) + content(500 截断)"。
     */
    private String renderSummary(NovelMaterialDO m) {
        StringBuilder sb = new StringBuilder();
        String typeLabel = safe(m.getType()).toUpperCase();
        sb.append("### [").append(typeLabel).append("] ").append(safe(m.getTitle())).append("\n");

        if (m.getSummary() != null && !m.getSummary().isBlank()) {
            sb.append("- 概要: ").append(truncate(m.getSummary(), OTHER_SUMMARY_MAX_CHARS)).append("\n");
        }

        if (m.getContent() != null && !m.getContent().isBlank()) {
            sb.append("- 内容: ").append(truncate(m.getContent(), OTHER_CONTENT_MAX_CHARS)).append("\n");
        }

        // payload（类型特有字段）也截断注入
        if (m.getPayload() != null && !m.getPayload().isBlank()) {
            sb.append("- payload: ").append(truncate(m.getPayload(), OTHER_CONTENT_MAX_CHARS)).append("\n");
        }
        return sb.toString().trim();
    }

    /**
     * 追加 CharacterProfile 5 段（外人印象 + 真实底色 + 行为规则 + 细节素材库 + 写作禁令）。
     *
     * <p>注：CharacterProfile.metadata 字段引用了未定义的 CharacterProfileMetadata 类型（已知遗留问题，非 P0 修复范围）。
     * 此处仅渲染已定义的 5 段。
     */
    private void appendCharacterProfile(StringBuilder sb, CharacterProfile p) {
        // 1. 外人印象（表层公开展现）
        if (p.getExternalImpression() != null) {
            var ei = p.getExternalImpression();
            if (ei.getGeneralDemeanor() != null) {
                sb.append("- 外人印象: ").append(ei.getGeneralDemeanor()).append("\n");
            }
            if (ei.getConstraints() != null && !ei.getConstraints().isEmpty()) {
                sb.append("- 外人印象约束: ")
                  .append(String.join(" / ", ei.getConstraints()))
                  .append("\n");
            }
        }

        // 2. 真实底色（深层恒定内核）
        if (p.getInnerCore() != null) {
            var ic = p.getInnerCore();
            if (ic.getUltimateFear() != null) sb.append("- 终极恐惧: ").append(ic.getUltimateFear()).append("\n");
            if (ic.getUltimateDesire() != null) sb.append("- 终极渴望: ").append(ic.getUltimateDesire()).append("\n");
            if (ic.getSelfIdentityMechanism() != null) {
                sb.append("- 自我认同机制: ").append(ic.getSelfIdentityMechanism()).append("\n");
            }
        }

        // 3. 行为规则（4 件套）
        if (p.getBehaviorRules() != null) {
            var br = p.getBehaviorRules();
            if (br.getDefaultBehavior() != null) {
                sb.append("- 常态行为: ").append(br.getDefaultBehavior()).append("\n");
            }
            if (br.getTriggerConditions() != null && !br.getTriggerConditions().isEmpty()) {
                sb.append("- 触发条件: ")
                  .append(String.join(" / ", br.getTriggerConditions()))
                  .append("\n");
            }
            if (br.getTriggeredResponse() != null) {
                sb.append("- 触发后: ").append(br.getTriggeredResponse()).append("\n");
            }
        }

        // 4. 细节素材库（必带联动）
        if (p.getDetailPool() != null && p.getDetailPool().getMandatoryLinkedDetails() != null
            && !p.getDetailPool().getMandatoryLinkedDetails().isEmpty()) {
            sb.append("- 必带细节: ")
              .append(String.join(" / ", p.getDetailPool().getMandatoryLinkedDetails()))
              .append("\n");
        }

        // 5. 写作禁令（前 6 条）
        if (p.getWritingProhibitions() != null && !p.getWritingProhibitions().isEmpty()) {
            int max = Math.min(p.getWritingProhibitions().size(), 6);
            sb.append("- 写作禁令: ");
            for (int i = 0; i < max; i++) {
                if (i > 0) sb.append(" | ");
                sb.append(p.getWritingProhibitions().get(i));
            }
            sb.append("\n");
        }
    }

    /**
     * 退化渲染（CHARACTER 但 payload 缺失）。
     */
    private void appendFallback(StringBuilder sb, NovelMaterialDO m) {
        if (m.getSummary() != null && !m.getSummary().isBlank()) {
            sb.append("- 概要: ").append(truncate(m.getSummary(), OTHER_SUMMARY_MAX_CHARS)).append("\n");
        }
        if (m.getContent() != null && !m.getContent().isBlank()) {
            sb.append("- 内容: ").append(truncate(m.getContent(), OTHER_CONTENT_MAX_CHARS)).append("\n");
        }
    }

    /**
     * 反序列化 CharacterProfile（payload 缺失或 JSON 异常返回 null）。
     */
    private CharacterProfile parseProfile(String payload) {
        if (payload == null || payload.isBlank()) return null;
        try {
            return CHARACTER_PAYLOAD_MAPPER.readValue(payload, CharacterProfile.class);
        } catch (Exception e) {
            log.debug("[SPI L4] CharacterProfile 反序列化失败: {}", e.getMessage());
            return null;
        }
    }

    private static String safe(String s) {
        return s == null ? "（无）" : s;
    }

    private static String truncate(String s, int max) {
        if (s == null) return "";
        return s.length() > max ? s.substring(0, max) + "……" : s;
    }
}