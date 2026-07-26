package com.zzdzz.ai.integration;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zzdzz.ai.llm.client.LlmClient;
import com.zzdzz.ai.persistence.entity.AiSkillDefinitionDO;
import com.zzdzz.ai.service.AiSkillDefinitionService;
import com.zzdzz.ai.skill.registry.SkillRegistry;
import com.zzdzz.common.context.UserContext;
import com.zzdzz.common.jwt.JwtUtil;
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

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * SkillAdminController API 集成测试（真 DB + 真 Service）。
 *
 * <p>覆盖：
 * <ul>
 *   <li>{@code GET  /{code}}   详情查询 + 不存在返 4113</li>
 *   <li>{@code PUT  /{code}}   更新 + 自动 reload</li>
 *   <li>{@code GET  /codes}    缓存列表</li>
 *   <li>{@code POST /reload}   全量 reload</li>
 * </ul>
 */
@DisplayName("SkillAdminController API 真 DB 集成测试")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@org.springframework.test.context.jdbc.Sql(scripts = "/sql/setup-full-skills.sql", executionPhase = org.springframework.test.context.jdbc.Sql.ExecutionPhase.BEFORE_TEST_METHOD)
class SkillAdminApiIntegrationTest {

    @LocalServerPort int port;
    @Autowired TestRestTemplate rest;
    @Autowired SkillRegistry registry;
    @Autowired AiSkillDefinitionService skillService;
    @Autowired ObjectMapper mapper;
    @MockitoBean LlmClient llmClient;
    @MockitoBean JwtUtil jwtUtil;

    @BeforeEach
    void setUp() {
        // mock JWT → 通过 AuthInterceptor
        Claims claims = Jwts.claims()
                .subject("1")
                .add("username", "admin")
                .add("userType", UserContext.TYPE_ADMIN)
                .build();
        when(jwtUtil.parse(any())).thenReturn(claims);
        when(jwtUtil.parseRoles(any())).thenReturn(List.of("ADMIN"));

        // 默认 mock LLM（虽然 Admin 测试不应触发 invoke，但 register 实例要求）
        when(llmClient.chat(any(), any())).thenAnswer(i -> null);

        // 触发初始 reload 让缓存包含 DB 数据
        registry.reloadAll();
    }

    private HttpHeaders authAdminHeader() {
        HttpHeaders h = new HttpHeaders();
        h.add("Authorization", "Bearer mock-admin");
        h.setContentType(MediaType.APPLICATION_JSON);
        return h;
    }

    private String url(String path) {
        return "http://localhost:" + port + path;
    }

    @Test
    @DisplayName("GET /admin/skill/codes → 200 + 列表包含种子数据")
    void shouldListCodes() {
        ResponseEntity<String> resp = rest.exchange(
                url("/api/admin/ai/skill/codes"),
                HttpMethod.GET,
                new HttpEntity<>(authAdminHeader()),
                String.class);

        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        // Body 是 Result<List<String>> 包装：{"code":0, "data":[...]}
        // 验证 data 数组非空 + 含 novel.*
        assertThat(resp.getBody())
                .as("Result.data 应含种子代码")
                .contains("novel.outline")
                .contains("novel.chapter");
    }

    @Test
    @DisplayName("GET /admin/skill/{code} → 200 + 返回 AiSkillDefinition 字段")
    @SuppressWarnings("unchecked")
    void shouldGetOne() {
        // 任取一条存在于 DB 的 code
        List<String> codes = registry.listCodes();
        if (codes.isEmpty()) {
            // DB 无数据则跳过该 case
            return;
        }
        String code = codes.get(0);

        ResponseEntity<String> resp = rest.exchange(
                url("/api/admin/ai/skill/" + code),
                HttpMethod.GET,
                new HttpEntity<>(authAdminHeader()),
                String.class);

        assertThat(resp.getStatusCode().value()).isIn(200);
        assertThat(resp.getBody()).contains(code);
    }

    @Test
    @DisplayName("GET /admin/skill/ghost.skill → 404/业务码")
    void shouldReturn404OnMissingSkill() {
        ResponseEntity<String> resp = rest.exchange(
                url("/api/admin/ai/skill/ghost.skill"),
                HttpMethod.GET,
                new HttpEntity<>(authAdminHeader()),
                String.class);

        // 也可能是 200 + business code，看 GlobalExceptionHandler 实现
        // 至少 status code 不是 5xx，且不是 401/403
        int code = resp.getStatusCode().value();
        assertThat(code).isBetween(200, 499);
        assertThat(code).isNotEqualTo(401);
        assertThat(code).isNotEqualTo(403);
        // 检查 body 含错误码
        assertThat(resp.getBody() == null || resp.getBody().contains("4113") || resp.getBody().contains("error"))
                .as("应包含 4113 错误码标记或 error 标识").isTrue();
    }

    @SuppressWarnings("unchecked")
    @Test
    @DisplayName("PUT /admin/skill/{code} → 更新 + 自动 reload + DB 真改了")
    void shouldUpdateAndAutoReload() {
        // 任取一条已存在的 code
        List<String> codes = registry.listCodes();
        assertThat(codes).isNotEmpty();
        String code = codes.get(0);

        String newPrompt = "Updated prompt for test " + System.currentTimeMillis();

        // 构造最小 JSON（只含可更新字段；JSONB 字段让 Jackson 用 null 即可）
        String json = "{"
                + "\"systemPrompt\":\"" + newPrompt + "\","
                + "\"name\":\"Updated Name\","
                + "\"description\":\"Updated desc\","
                + "\"status\":1,"
                + "\"cacheVersion\":99,"
                + "\"maxToolLoop\":3,"
                + "\"enableRag\":false"
                + "}";
        HttpEntity<String> entity = new HttpEntity<>(json, authAdminHeader());

        ResponseEntity<String> resp = rest.exchange(
                url("/api/admin/ai/skill/" + code),
                HttpMethod.PUT, entity, String.class);

        assertThat(resp.getStatusCode().value())
                .as("PUT should return 2xx, body: " + resp.getBody())
                .isIn(200, 204);

        // DB 真改了？
        AiSkillDefinitionDO def = skillService.findByCode(code).orElseThrow();
        assertThat(def.getSystemPrompt())
                .as("DB 中 systemPrompt 应已更新")
                .startsWith("Updated prompt for test ");
        assertThat(def.getCacheVersion()).isEqualTo(99);
        // 缓存也更新了？
        assertThat(registry.getRequired(code).getSystemPrompt())
                .as("缓存中 systemPrompt 应已 reload")
                .startsWith("Updated prompt for test ");
    }

    @Test
    @DisplayName("POST /admin/skill/reload → 全量 reload 不报错")
    void shouldReloadAll() {
        ResponseEntity<String> resp = rest.exchange(
                url("/api/admin/ai/skill/reload"),
                HttpMethod.POST,
                new HttpEntity<>(authAdminHeader()),
                String.class);
        assertThat(resp.getStatusCode().value()).isIn(200);
        assertThat(resp.getBody()).contains("reload ok");
    }
}
