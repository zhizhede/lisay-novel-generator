package com.zzdzz.ai.integration;

import com.zzdzz.ai.api.form.InvokeRequest;
import com.zzdzz.ai.llm.client.LlmClient;
import com.zzdzz.ai.llm.model.LlmChatResult;
import com.zzdzz.ai.skill.registry.SkillRegistry;
import com.zzdzz.common.context.UserContext;
import com.zzdzz.common.jwt.JwtUtil;
import com.zzdzz.common.result.Result;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.jdbc.Sql;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * SkillInvoke 端到端测试 —— <b>真数据真 DB + 真 HTTP</b>。
 *
 * <p>真实 PG + 真实 SkillRegistry + 真实 Tomcat，只 mock LLM（避免每次测试烧钱）。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Sql(scripts = "/sql/test-skill-seed.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
@Sql(scripts = "/sql/cleanup-test-data.sql", executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD)
@DisplayName("SkillInvoke HTTP 端到端（真实 DB）")
class SkillInvokeE2ETest {

    @LocalServerPort int port;
    @Autowired TestRestTemplate rest;
    @Autowired SkillRegistry registry;

    @MockitoBean LlmClient llmClient;
    @MockitoBean JwtUtil jwtUtil;

    @BeforeEach
    void setUp() {
        // JWT mock（AuthInterceptor 需要）
        Claims claims = Jwts.claims()
                .subject("1")
                .add("username", "tester")
                .add("userType", UserContext.TYPE_CLIENT)
                .build();
        when(jwtUtil.parse(any())).thenReturn(claims);
        when(jwtUtil.parseRoles(any())).thenReturn(List.of("USER"));

        // 真实 reload（每个测试前从真 DB 加载）
        registry.reloadAll();
    }

    private String url(String path) {
        return "http://localhost:" + port + path;
    }

    private HttpHeaders authJsonHeader() {
        HttpHeaders h = new HttpHeaders();
        h.add("Authorization", "Bearer mock-token");
        h.setContentType(MediaType.APPLICATION_JSON);
        return h;
    }

    private HttpHeaders authHeader() {
        HttpHeaders h = new HttpHeaders();
        h.add("Authorization", "Bearer mock-token");
        return h;
    }

    @Test
    @DisplayName("完整链路：HTTP → 真 DB → Engine → Mock LLM → JSON")
    @SuppressWarnings("unchecked")
    void shouldCompleteEnd2End() {
        when(llmClient.chat(any(), any())).thenReturn(
                LlmChatResult.builder()
                        .model("test-model")
                        .content("Mocked LLM response")
                        .promptTokens(10)
                        .completionTokens(5)
                        .build());

        InvokeRequest req = new InvokeRequest();
        req.setSkillCode("test.e2e");
        req.setUserInput("say hi");

        HttpEntity<InvokeRequest> entity = new HttpEntity<>(req, authJsonHeader());
        ResponseEntity<Result> resp = rest.exchange(
                url("/api/client/ai/skill/invoke"), HttpMethod.POST, entity, Result.class);

        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        assertThat(resp.getBody().getCode()).isEqualTo(0);
        Map<String, Object> data = (Map<String, Object>) resp.getBody().getData();
        assertThat(data).isNotNull();
        assertThat(data.get("success")).isEqualTo(true);
        assertThat(data.get("content")).isEqualTo("Mocked LLM response");
        assertThat(data.get("skillCode")).isEqualTo("test.e2e");
    }

    @Test
    @DisplayName("Skill 不存在 → data.errorCode=4113")
    @SuppressWarnings("unchecked")
    void shouldReturnSkillNotFound() {
        InvokeRequest req = new InvokeRequest();
        req.setSkillCode("ghost.skill");
        req.setUserInput("hi");
        req.setVars(Map.of());

        HttpEntity<InvokeRequest> entity = new HttpEntity<>(req, authJsonHeader());
        ResponseEntity<Result> resp = rest.exchange(
                url("/api/client/ai/skill/invoke"), HttpMethod.POST, entity, Result.class);

        assertThat(resp.getBody().getCode()).isEqualTo(0);
        Map<String, Object> data = (Map<String, Object>) resp.getBody().getData();
        assertThat(data.get("success")).isEqualTo(false);
        assertThat(((Number) data.get("errorCode")).intValue()).isEqualTo(4113);
    }

    @Test
    @DisplayName("Admin Health：返回 loadedSkills=N（含真实 DB 数据）")
    @SuppressWarnings("unchecked")
    void shouldReturnAdminHealth() {
        // Admin 端点需要 ADMIN token —— 此测试单独覆盖
        Claims adminClaims = Jwts.claims()
                .subject("99")
                .add("username", "admin")
                .add("userType", UserContext.TYPE_ADMIN)
                .build();
        when(jwtUtil.parse(any())).thenReturn(adminClaims);

        HttpEntity<Void> entity = new HttpEntity<>(authHeader());
        ResponseEntity<Result> resp = rest.exchange(
                url("/api/admin/ai/skill/health"), HttpMethod.GET, entity, Result.class);

        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        Map<String, Object> data = (Map<String, Object>) resp.getBody().getData();
        assertThat(data).isNotNull();
        // 至少 9 条（3 种子 + 6 test 数据）
        assertThat(((Number) data.get("loadedSkills")).intValue()).isGreaterThanOrEqualTo(9);
        assertThat(data.get("phase")).isEqualTo("P1");
    }

    @Test
    @DisplayName("中文 prompt：JSON 序列化不乱码 + 真实 DB 读取")
    @SuppressWarnings("unchecked")
    void shouldHandleChineseUserInput() {
        when(llmClient.chat(any(), any())).thenReturn(
                LlmChatResult.builder().model("m").content("玄幻大纲已生成").build());

        InvokeRequest req = new InvokeRequest();
        req.setSkillCode("test.cn");
        req.setUserInput("写玄幻大纲");
        req.setVars(Map.of("genre", "玄幻"));

        HttpEntity<InvokeRequest> entity = new HttpEntity<>(req, authJsonHeader());
        ResponseEntity<Result> resp = rest.exchange(
                url("/api/client/ai/skill/invoke"), HttpMethod.POST, entity, Result.class);

        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        Map<String, Object> data = (Map<String, Object>) resp.getBody().getData();
        assertThat((String) data.get("content")).contains("玄幻大纲");
    }

    @Test
    @DisplayName("无 Authorization header → UNAUTHORIZED (1001)")
    void shouldRejectWithoutAuth() {
        InvokeRequest req = new InvokeRequest();
        req.setSkillCode("test.e2e");
        req.setUserInput("hi");

        HttpHeaders noAuth = new HttpHeaders();
        noAuth.setContentType(MediaType.APPLICATION_JSON);
        HttpEntity<InvokeRequest> entity = new HttpEntity<>(req, noAuth);
        ResponseEntity<Result> resp = rest.exchange(
                url("/api/client/ai/skill/invoke"), HttpMethod.POST, entity, Result.class);

        assertThat(resp.getBody().getCode()).isEqualTo(1001);
    }
}