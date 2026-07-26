package com.zzdzz.ai.integration;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import javax.sql.DataSource;
import java.io.File;
import java.nio.file.Files;
import java.sql.Connection;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * init.sql 真实执行验证（Testcontainers）。
 *
 * <p>目标：在干净的 PostgreSQL（含 pgvector）上执行 src/main/resources/db/init.sql，
 * 验证 DDL 真的能跑通 + 种子数据正确插入 + HNSW 索引创建成功。
 *
 * <p><b>注意</b>：需要 Docker 环境。无 Docker 自动跳过（@Container disabledWithoutDocker）。
 */
@Tag("integration")
@Tag("docker")
@Testcontainers(disabledWithoutDocker = true)
@DisplayName("init.sql 在干净 PostgreSQL 上真实执行（需 Docker）")
class InitSqlExecutionTest {

    /**
     * pgvector 镜像（推荐 16+，含 vector 扩展 + HNSW 支持）。
     */
    @Container
    @SuppressWarnings("resource")
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("pgvector/pgvector:pg16")
            .withDatabaseName("novel_generator")
            .withUsername("postgres")
            .withPassword("postgres")
            .withReuse(true);

    @Test
    @DisplayName("启动 PG 容器 + 验证 pgvector 扩展可用")
    void shouldStartPostgresWithPgvector() {
        assertThat(postgres.isRunning()).isTrue();
        try (Connection conn = postgres.createConnection("")) {
            // 验证 pgvector 扩展
            boolean hasVector = conn.createStatement().executeQuery(
                    "SELECT 1 FROM pg_extension WHERE extname = 'vector'"
            ).next();
            assertThat(hasVector)
                    .as("pgvector 扩展必须启用（HNSW 索引依赖）")
                    .isTrue();
        } catch (Exception e) {
            throw new AssertionError("PG 容器启动失败", e);
        }
    }

    @Test
    @DisplayName("执行 init.sql → 3 张 AI 表 + HNSW 索引 + 3 条 Skill 种子数据")
    void shouldExecuteInitSqlSuccessfully() throws Exception {
        // 1. 获取 JDBC URL
        DataSource ds = new SimpleDataSource(
                postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
        JdbcTemplate jdbc = new JdbcTemplate(ds);

        // 2. 启用 pgvector（在执行 DDL 前必须）
        jdbc.execute("CREATE EXTENSION IF NOT EXISTS vector");

        // 3. 执行 init.sql
        File sqlFile = new ClassPathResource("db/init.sql").getFile();
        String sql = Files.readString(sqlFile.toPath());

        try (Connection conn = ds.getConnection()) {
            ScriptUtils.executeSqlScript(conn, new org.springframework.core.io.FileSystemResource(sqlFile));
        }

        // 4. 验证 3 张 AI 表
        List<String> tables = jdbc.queryForList(
                "SELECT tablename FROM pg_tables WHERE schemaname = 'public' AND tablename LIKE 'ai_%'",
                String.class);
        assertThat(tables)
                .as("3 张 AI 表必须存在")
                .containsExactlyInAnyOrder("ai_skill_definition", "ai_tool_definition", "ai_knowledge_chunk");

        // 5. 验证 HNSW 索引
        Integer hnswCount = jdbc.queryForObject(
                "SELECT COUNT(*) FROM pg_indexes WHERE indexname = 'idx_ai_kc_embedding_hnsw'",
                Integer.class);
        assertThat(hnswCount)
                .as("HNSW 索引必须创建")
                .isEqualTo(1);

        // 6. 验证 Skill 种子数据
        List<Map<String, Object>> skills = jdbc.queryForList(
                "SELECT code, status, cache_version FROM ai_skill_definition ORDER BY code");
        assertThat(skills)
                .as("3 条 Skill 种子数据")
                .hasSize(3);

        // 第一条应是 novel.outline ACTIVE v1
        assertThat(skills.get(0).get("code")).isEqualTo("novel.outline");
        assertThat(skills.get(0).get("status")).isEqualTo("ACTIVE");
        assertThat(((Number) skills.get(0).get("cache_version")).intValue()).isEqualTo(1);

        // 7. 验证 ai_knowledge_chunk 的 vector 列存在
        Integer vecCols = jdbc.queryForObject(
                "SELECT COUNT(*) FROM information_schema.columns " +
                        "WHERE table_name = 'ai_knowledge_chunk' AND column_name = 'embedding'",
                Integer.class);
        assertThat(vecCols).isEqualTo(1);
    }

    @Test
    @DisplayName("幂等性：第二次执行 init.sql 不报错（ON CONFLICT DO NOTHING）")
    void shouldBeIdempotent() throws Exception {
        DataSource ds = new SimpleDataSource(
                postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
        JdbcTemplate jdbc = new JdbcTemplate(ds);
        jdbc.execute("CREATE EXTENSION IF NOT EXISTS vector");

        File sqlFile = new ClassPathResource("db/init.sql").getFile();
        try (Connection conn = ds.getConnection()) {
            // 执行两次，第二次应该全部跳过
            ScriptUtils.executeSqlScript(conn,
                    new org.springframework.core.io.FileSystemResource(sqlFile));
            ScriptUtils.executeSqlScript(conn,
                    new org.springframework.core.io.FileSystemResource(sqlFile));
        }

        // 仍然只有 3 条 skill
        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM ai_skill_definition", Integer.class);
        assertThat(count).isEqualTo(3);
    }

    /** 极简 DataSource 包装（避免引入 spring-boot-starter-jdbc 配置） */
    private static class SimpleDataSource implements DataSource {
        private final String url;
        private final String user;
        private final String pass;

        SimpleDataSource(String url, String user, String pass) {
            this.url = url;
            this.user = user;
            this.pass = pass;
        }

        @Override public Connection getConnection() throws java.sql.SQLException {
            return java.sql.DriverManager.getConnection(url, user, pass);
        }
        @Override public Connection getConnection(String u, String p) throws java.sql.SQLException {
            return java.sql.DriverManager.getConnection(url, u, p);
        }
        @Override public java.io.PrintWriter getLogWriter() { return null; }
        @Override public void setLogWriter(java.io.PrintWriter out) {}
        @Override public void setLoginTimeout(int seconds) {}
        @Override public int getLoginTimeout() { return 0; }
        @Override public java.util.logging.Logger getParentLogger() { return null; }
        @Override public <T> T unwrap(Class<T> iface) { return null; }
        @Override public boolean isWrapperFor(Class<?> iface) { return false; }
    }
}
