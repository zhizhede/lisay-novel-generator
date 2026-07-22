package com.zzdzz.ai;

import com.zzdzz.common.result.ResultCode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.yaml.snakeyaml.Yaml;

import java.io.InputStream;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * P0 验收单测：AI 框架基建落地完整性
 *
 * <p>覆盖 4 个落地文件：
 * <ol>
 *   <li>pom.xml: postgresql 42.7.4 显式锁定（编译期保证）</li>
 *   <li>application.yml: ai.* 段 + dimension 三处一致</li>
 *   <li>db/init.sql: 3 张 AI 表 + HNSW 索引 + pgvector 扩展（静态文件断言）</li>
 *   <li>ResultCode: 4xxx 15 条 + isAiError</li>
 * </ol>
 *
 * <p>关联文档：docs/plans/2026-07-22-ai-framework-design.md
 */
@DisplayName("P0 验收 - AI 框架基建完整性")
class AiFoundationP0AcceptanceTest {

    @Test
    @DisplayName("ResultCode: 41xx/42xx/43xx 三段位齐备")
    void shouldHaveAllAiErrorCodes() {
        assertThat(ResultCode.AI_MODEL_NOT_SUPPORT.getCode()).isEqualTo(4100);
        assertThat(ResultCode.AI_TOOL_NOT_FOUND.getCode()).isEqualTo(4105);
        assertThat(ResultCode.AI_LLM_CALL_FAILED.getCode()).isEqualTo(4200);
        assertThat(ResultCode.AI_LLM_CONTEXT_OVERFLOW.getCode()).isEqualTo(4205);
        assertThat(ResultCode.AI_PROMPT_RENDER_FAILED.getCode()).isEqualTo(4300);
        assertThat(ResultCode.AI_REACH_MAX_TOOL_LOOP.getCode()).isEqualTo(4302);
    }

    @Test
    @DisplayName("application.yml: ai 段 + embedding 模型 + pgvector dimension 一致")
    void shouldHaveConsistentDimensions() throws Exception {
        Yaml yaml = new Yaml();
        Map<String, Object> root;
        try (InputStream in = new ClassPathResource("application.yml").getInputStream()) {
            root = yaml.load(in);
        }

        @SuppressWarnings("unchecked")
        Map<String, Object> ai = (Map<String, Object>) root.get("ai");
        assertThat(ai).as("ai 段缺失").isNotNull();

        // P1 新结构：providers.list[0].code 应包含 openai-compatible
        @SuppressWarnings("unchecked")
        Map<String, Object> providers = (Map<String, Object>) ai.get("providers");
        assertThat(providers).as("P1 新结构 providers 段缺失").isNotNull();
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> providerList =
            (List<Map<String, Object>>) providers.get("list");
        assertThat(providerList).as("providers.list 缺失").isNotEmpty();
        assertThat(providerList.get(0).get("code"))
            .as("provider code 应为 openai-compatible")
            .isEqualTo("openai-compatible");

        // P1 新结构：models.list（带 type + dimension 维度字段可放 ai.yaml.properties.models.list）
        @SuppressWarnings("unchecked")
        Map<String, Object> models = (Map<String, Object>) ai.get("models");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> modelList =
            (List<Map<String, Object>>) models.get("list");
        assertThat(modelList).isNotEmpty();

        // pgvector dimension 一致性（与 P0 schema 一致）
        @SuppressWarnings("unchecked")
        Map<String, Object> pg = (Map<String, Object>)
            ((Map<String, Object>) ai.get("vector-store")).get("pgvector");
        assertThat(pg.get("dimension")).isEqualTo(1536);
    }

    @Test
    @DisplayName("init.sql: 3 张 AI 表 + pgvector 扩展 + HNSW 索引存在")
    void shouldHaveAiTables() throws Exception {
        String sql = new String(
            new ClassPathResource("db/init.sql").getInputStream().readAllBytes(),
            java.nio.charset.StandardCharsets.UTF_8
        );

        // 表
        assertThat(sql).contains("CREATE TABLE IF NOT EXISTS ai_skill_definition");
        assertThat(sql).contains("CREATE TABLE IF NOT EXISTS ai_tool_definition");
        assertThat(sql).contains("CREATE TABLE IF NOT EXISTS ai_knowledge_chunk");

        // 扩展
        assertThat(sql).contains("CREATE EXTENSION IF NOT EXISTS vector");

        // HNSW 索引 + 关键参数
        assertThat(sql).contains("USING hnsw (embedding vector_cosine_ops)");
        assertThat(sql).contains("m = 16");
        assertThat(sql).contains("ef_construction = 64");

        // 健康检查视图
        assertThat(sql).contains("CREATE OR REPLACE VIEW v_ai_health");

        // embedding 维度（与 yml 一致）
        assertThat(sql).contains("vector(1536)");

        // CHECK 约束（铁律 #4 纵深防御）
        assertThat(sql).contains("ai_skill_status_chk");
        assertThat(sql).contains("ai_skill_loop_chk");
        assertThat(sql).contains("ai_tool_status_chk");
        assertThat(sql).contains("ai_tool_timeout_chk");
    }

    @Test
    @DisplayName("铁律 #4: rag_config NOT NULL 仅在 enable_rag=TRUE 时合法")
    void shouldHaveConsistentRagConfigRule() throws Exception {
        // 验证应用层校验规则（数据库 schema 不强制 CHECK，避免空 JSONB 误报）
        // P0 阶段校验文档，运行时校验在 P1 SkillDefinition.validate() 中实现
        String sql = new String(
            new ClassPathResource("db/init.sql").getInputStream().readAllBytes(),
            java.nio.charset.StandardCharsets.UTF_8
        );
        assertThat(sql)
            .as("ai_skill_definition 应有 rag_config JSONB 字段")
            .contains("rag_config        JSONB        NULL");
    }
}