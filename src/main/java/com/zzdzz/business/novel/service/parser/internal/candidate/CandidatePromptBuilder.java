package com.zzdzz.business.novel.service.parser.internal.candidate;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.List;

/**
 * 候选清单 → Prompt 序列化器（Layer 1 → Layer 2 衔接）。
 *
 * <h2>用途</h2>
 * 把 {@link ChapterBoundaryCandidateGenerator} 产生的候选清单序列化为两种形态：
 * <ol>
 *   <li><b>XML 段落</b>：注入到 {@code SkillRequest.userInput} 头部，让 LLM 看到候选证据链</li>
 *   <li><b>JSON 字符串</b>：注入到 {@code SkillRequest.vars["candidatesJson"]}，供 v6 模板使用</li>
 * </ol>
 *
 * <h2>设计取舍</h2>
 * <ul>
 *   <li>序列化时只暴露有用的字段：title / startOffset / endOffset / confidence + 证据条数。
 *       完整 evidence 留在 AuditLog 供审核 UI。</li>
 *   <li>XML 段落约 200 字节/候选，30 万字符小说典型 80 候选，注入 ~16KB，远少于重新分析全文（~400KB）</li>
 * </ul>
 *
 * <p><b>NOT</b> 依赖 Spring —— 可被纯单测直接构造。
 *
 * @author novel-generator
 * @since 2026-08-09 (Layer 1 v0.2 Phase 2)
 */
public class CandidatePromptBuilder {

    private final ObjectMapper objectMapper;

    public CandidatePromptBuilder(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    /**
     * 把候选清单序列化为 XML 段落（"PRESERVED" prefix + JSON body），拼到 userInput 头部。
     *
     * <p>XML 包裹而非裸 JSON，是因为 prompt 模板里会把全文拼在后面，
     * 必须用明确边界避免 LLM 把 JSON 当成原文。
     */
    public String buildXmlBlock(List<ChapterBoundaryCandidate> candidates) {
        StringBuilder sb = new StringBuilder(256);
        sb.append("<suggested_chapter_boundaries>\n");
        sb.append("Below are rule-based candidates (confidence 0-100, evidence count = n).\n");
        sb.append("Use them as the starting point. CONFIRM, ADJUST title, or ADD new ones.\n");
        sb.append("Return JSON array: [{\"title\":\"...\",\"startOffset\":N,\"endOffset\":N}]\n");
        sb.append("---\n");
        sb.append(asJsonArray(candidates));
        sb.append("\n---\n");
        sb.append("</suggested_chapter_boundaries>\n\n");
        sb.append("<full_text>\n");
        return sb.toString();
    }

    /**
     * 配套的 close-tag（让 Layer 2 拼装 userInput 时结尾闭合）。
     */
    public static String getXmlBlockSuffix() {
        return "\n</full_text>";
    }

    /**
     * 序列化为 JSON 数组（[{title, startOffset, endOffset, confidence, evidenceCount}]）。
     * 当 skill 模板里用 ${candidatesJson} 直接替换时使用。
     */
    public String asJsonArray(List<ChapterBoundaryCandidate> candidates) {
        ArrayNode arr = objectMapper.createArrayNode();
        for (ChapterBoundaryCandidate c : candidates) {
            ObjectNode n = arr.addObject();
            n.put("title", c.getTitle());
            n.put("startOffset", c.getStartOffset());
            n.put("endOffset", c.getEndOffset());
            n.put("confidence", c.getConfidence());
            n.put("evidenceCount", c.getEvidence() == null ? 0 : c.getEvidence().size());
            // 仅暴露主规则名（节省 token，完整 evidence 留在审计）
            if (c.getEvidence() != null && !c.getEvidence().isEmpty()) {
                n.put("primaryRule", c.getEvidence().get(0).rule().name());
            }
        }
        try {
            return objectMapper.writeValueAsString(arr);
        } catch (Exception e) {
            throw new RuntimeException("候选清单 JSON 序列化失败", e);
        }
    }
}
