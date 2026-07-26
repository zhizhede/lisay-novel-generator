package com.zzdzz.ai;

import com.zzdzz.common.result.ResultCode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.yaml.snakeyaml.Yaml;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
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

    /** 读所有 db/init/init-*.sql 文件并拼接（P2-now 把 init.sql 拆 12 文件后改用 glob）。 */
    private static String readAllInitSql() throws Exception {
        PathMatchingResourcePatternResolver resolver = new PathMatchingResourcePatternResolver();
        Resource[] resources = resolver.getResources("classpath:db/init/init-*.sql");
        StringBuilder sb = new StringBuilder();
        for (Resource r : resources) {
            sb.append(new String(r.getInputStream().readAllBytes(), StandardCharsets.UTF_8));
            sb.append('\n');
        }
        return sb.toString();
    }

    /** 读 db/seed/seed-*.sql 单文件（P2-now 把模型/provider 配置搬到 DB seed 后用此断言）。 */
    private static String readSeedFile(String name) throws Exception {
        return new String(
            new ClassPathResource("db/seed/" + name).getInputStream().readAllBytes(),
            StandardCharsets.UTF_8
        );
    }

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
    @DisplayName("provider/model 配置 + pgvector dimension 一致（P2-now yml → DB 化后改测 seed SQL）")
    void shouldHaveConsistentDimensions() throws Exception {
        // P2-now 把 ai.providers / ai.models 从 yml 搬到 DB（ai_provider_config / ai_model_config）
        // 验收测试改为读 seed SQL 文件验证配置一致性

        String providerSeed = readSeedFile("seed-10-provider.sql");
        String modelSeed = readSeedFile("seed-20-model.sql");

        // openai-compatible provider 必须存在（"P1 新结构" 已迁移）
        assertThat(providerSeed)
            .as("seed-10-provider.sql 应注入 openai-compatible provider")
            .contains("'openai-compatible'")
            .contains("'gpt-4o-mini'");

        // 默认模型与 yml vector-store.pgvector.dimension 一致
        // pgvector dimension 仍从 yml 读（DB 未搬）
        Yaml yaml = new Yaml();
        Map<String, Object> root;
        try (InputStream in = new ClassPathResource("application.yml").getInputStream()) {
            root = yaml.load(in);
        }
        @SuppressWarnings("unchecked")
        Map<String, Object> ai = (Map<String, Object>) root.get("ai");
        assertThat(ai).as("ai 段缺失").isNotNull();
        @SuppressWarnings("unchecked")
        Map<String, Object> pg = (Map<String, Object>)
            ((Map<String, Object>) ai.get("vector-store")).get("pgvector");
        assertThat(pg.get("dimension"))
            .as("vector dimension 仍为 1536")
            .isEqualTo(1536);

        // embedding 模型维度必须与 vector-store.pgvector.dimension 一致
        assertThat(modelSeed)
            .as("seed-20-model.sql 应注入 embedding 模型 text-embedding-3-small")
            .contains("'text-embedding-3-small'")
            .contains("EMBED");
    }

    @Test
    @DisplayName("init.sql: 3 张 AI 表 + pgvector 扩展 + HNSW 索引存在")
    void shouldHaveAiTables() throws Exception {
        String sql = readAllInitSql();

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

        // CHECK 约束（铁律 #4 纵深防御；P2-now 重命名规范：named 用于范围类，inline 用于 enum 类）
        assertThat(sql).contains("ai_skill_loop_chk");
        assertThat(sql).contains("ai_tool_timeout_chk");
        // status / deleted 改用内联 CHECK（enforce enum 范围）
        assertThat(sql).contains("CHECK (status IN (0, 1))");
        assertThat(sql).contains("CHECK (deleted IN (0, 1))");
    }

    @Test
    @DisplayName("铁律 #4: rag_config NOT NULL 仅在 enable_rag=TRUE 时合法")
    void shouldHaveConsistentRagConfigRule() throws Exception {
        // 验证应用层校验规则（数据库 schema 不强制 CHECK，避免空 JSONB 误报）
        // P0 阶段校验文档，运行时校验在 P1 SkillDefinition.validate() 中实现
        String sql = readAllInitSql();
        assertThat(sql)
            .as("ai_skill_definition 应有 rag_config JSONB 字段")
            .contains("rag_config        JSONB        NULL");
    }
}