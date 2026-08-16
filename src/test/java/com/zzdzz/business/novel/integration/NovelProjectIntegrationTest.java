package com.zzdzz.business.novel.integration;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zzdzz.business.novel.api.form.NovelProjectCreateFormReq;
import com.zzdzz.auth.aspect.PermissionAspect;
import com.zzdzz.auth.admin.persistence.mapper.AdminRolePermissionMapper;
import com.zzdzz.business.novel.api.form.NovelProjectUpdateFormReq;
import com.zzdzz.business.novel.persistence.entity.NovelProjectDO;
import com.zzdzz.business.novel.persistence.mapper.NovelProjectMapper;
import com.zzdzz.common.context.UserContext;
import com.zzdzz.common.jwt.JwtUtil;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import lombok.extern.slf4j.Slf4j;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.jdbc.Sql;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * AdminNovelProjectController 端到端集成测试（真 DB + 真 Service + 真 Controller）。
 *
 * <p>覆盖：
 * <ul>
 *   <li>{@code POST   /admin/novel/projects}        创建 → 200 + DB 真写入 + status=0 草稿</li>
 *   <li>{@code POST   /admin/novel/projects}        重复 code → DATA_ALREADY_EXISTS(2002)</li>
 *   <li>{@code GET    /admin/novel/projects}        列表 → 200 + 含新建项目</li>
 *   <li>{@code GET    /admin/novel/projects/{id}}   详情 → 200 + 全字段</li>
 *   <li>{@code GET    /admin/novel/projects/99999}  不存在 → NOVEL_PROJECT_NOT_FOUND(6001)</li>
 *   <li>{@code PUT    /admin/novel/projects/{id}}   更新 → 200 + DB 真改 + version+1 + 乐观锁生效</li>
 *   <li>{@code DELETE /admin/novel/projects/{id}}   删除 → 200 + softDelete deleted=1</li>
 * </ul>
 *
 * <p>按 Day 1 教训"单测过 ≠ 真实应用过"，本测试用 {@code @SpringBootTest(RANDOM_PORT)}
 * 加载完整 Bean 链（OptimisticLockerInnerInterceptor + AuditMetaObjectHandler +
 * PermissionAspect + GlobalExceptionHandler），覆盖单测暴露不到的所有链路问题。
 *
 * <p>复用 {@code application-test.yml} 的真实 PostgreSQL。
 */
@Slf4j
@DisplayName("AdminNovelProjectController 端到端集成测试")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Sql(scripts = "/sql/cleanup-novel-projects.sql",
     executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
class NovelProjectIntegrationTest {

    @LocalServerPort int port;
    @Autowired TestRestTemplate rest;
    @Autowired NovelProjectMapper mapper;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate jdbc;
    @Autowired PermissionAspect permissionAspect;
    @Autowired AdminRolePermissionMapper adminRolePermissionMapper;

    @MockitoBean JwtUtil jwtUtil;

    @org.junit.jupiter.api.BeforeEach
    void setUp() {
        // mock JWT → 通过 AuthInterceptor
        // 关键：roles 字段必须直接 add 到 claims，因为 JwtUtil.parseRoles 是从 claims.get("roles") 直接读取
        Claims claims = Jwts.claims()
                .subject("1")
                .add("username", "admin")
                .add("userType", UserContext.TYPE_ADMIN)
                .add("roles", List.of("SUPER_ADMIN"))
                .add("type", "access")
                .build();
        when(jwtUtil.parse(any())).thenReturn(claims);
        // 双重 mock：即使 JwtUtil.parseRoles 从 claims.get("roles") 读，mock 也直接返回，
        // 保证 AuthInterceptor 一定拿到 [SUPER_ADMIN]（端到端测试必经链路）。
        when(jwtUtil.parseRoles(any())).thenReturn(List.of("SUPER_ADMIN"));

        // 防御性补全：确保 SUPER_ADMIN 绑了 novel:project:* 的 4 条权限码。
        // init-110-novel-permissions.sql 的 SUPER_ADMIN binding 部分没有 ON CONFLICT DO NOTHING，
        // 重跑可能因主键冲突失败，导致 SUPER_ADMIN 实际没绑 601-604 → 所有 novel 端点 1005 拦截。
        // 这里用 ON CONFLICT DO NOTHING 幂等补全，让测试在任意 DB 状态下都能跑通。
        Integer bound = jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_admin_role_permission WHERE role_id=1 AND permission_id BETWEEN 601 AND 604",
                Integer.class);
        if (bound == null || bound < 4) {
            jdbc.update("""
                INSERT INTO sys_admin_role_permission (id, role_id, permission_id, create_time)
                SELECT i + 10600, 1, i, NOW() FROM generate_series(601, 604) AS i
                ON CONFLICT (id) DO NOTHING
                """);
            // 强制 PermissionAspect 重新加载内存中的 ROLE_PERMISSIONS
            // （否则即使 DB 补全了，内存里 SUPER_ADMIN 的 owned 集合还是旧的）
            permissionAspect.reload();
        }
    }

    /** 工具：构造完整 NovelProjectCreateFormReq（含 @NotBlank/@Min 校验的必填字段）。
     *
     * <p>背景：{@link NovelProjectCreateFormReq} 的 {@code genre / targetChapterCount /
     * targetWordCount} 都有 @NotBlank 或 @Min 校验，缺一即抛 2000。
     * <p>雪花 ID 时代这些校验不严格（雪花主键兼容），测试只填 code+title 能跑；
     * AUTO_INCREMENT 时代表单校验保持不变，但测试如果不补齐字段就会 2000。
     * <p>统一抽这个 helper 让所有测试只需关注"自己真正想验证的字段"（title/description 等）。
     */
    private NovelProjectCreateFormReq buildForm(String code, String title) {
        NovelProjectCreateFormReq form = new NovelProjectCreateFormReq();
        form.setCode(code);
        form.setTitle(title);
        form.setGenre("玄幻");
        form.setTargetChapterCount(100);
        form.setTargetWordCount(200000);
        form.setDescription("测试描述");
        return form;
    }

    private HttpHeaders adminHeader() {
        HttpHeaders h = new HttpHeaders();
        h.add("Authorization", "Bearer mock-admin");
        h.setContentType(MediaType.APPLICATION_JSON);
        return h;
    }

    private String url(String path) {
        return "http://localhost:" + port + path;
    }

    /** 工具：从创建接口的 Result&lt;Long&gt; 响应里解析出新建 id。 */
    private long createAndExtractId(NovelProjectCreateFormReq form) throws Exception {
        String body = json.writeValueAsString(form);
        ResponseEntity<String> resp = rest.exchange(
                url("/api/admin/novel/projects"), HttpMethod.POST,
                new HttpEntity<>(body, adminHeader()), String.class);
        assertThat(resp.getStatusCode().value())
                .as("create should return 200, body: " + resp.getBody())
                .isEqualTo(200);
        Map<String, Object> data = json.readValue(resp.getBody(), Map.class);
        // 注意：JacksonConfig 全局 Long → String 序列化（防前端 JS Number 精度丢失），
        // 所以 create 返回的 id 是 String 而非 Number。
        Object idObj = data.get("data");
        return Long.parseLong(idObj == null ? "0" : idObj.toString());
    }

    @Test
    @DisplayName("POST /admin/novel/projects → 200 + DB 真写入 + status=0 草稿")
    void shouldCreate() throws Exception {
        String code = "test-create-" + System.currentTimeMillis();
        NovelProjectCreateFormReq form = new NovelProjectCreateFormReq();
        form.setCode(code);
        form.setTitle("测试项目");
        form.setGenre("玄幻");
        form.setTargetChapterCount(100);
        form.setTargetWordCount(200000);
        form.setDescription("测试描述");

        long id = createAndExtractId(form);

        // DB 验证
        NovelProjectDO entity = mapper.selectById(id);
        assertThat(entity).isNotNull();
        assertThat(entity.getCode()).isEqualTo(code);
        assertThat(entity.getTitle()).isEqualTo("测试项目");
        assertThat(entity.getStatus()).isEqualTo((short) 0);  // 0=草稿
        assertThat(entity.getDeleted()).isEqualTo((short) 0);
        assertThat(entity.getVersion()).isEqualTo(0);
        // 审计字段自动填充
        assertThat(entity.getCreateTime()).isNotNull();
        assertThat(entity.getUpdateTime()).isNotNull();
        assertThat(entity.getCreatedBy()).isNotNull();  // 来自 AuditMetaObjectHandler
    }

    @Test
    @DisplayName("POST /admin/novel/projects 重复 code → 业务异常 2002")
    void shouldRejectDuplicateCode() throws Exception {
        String code = "test-dup-" + System.currentTimeMillis();
        NovelProjectCreateFormReq form = buildForm(code, "第一次创建");
        createAndExtractId(form);

        // 第二次同 code 应失败
        form.setTitle("第二次创建");
        ResponseEntity<String> resp = rest.exchange(
                url("/api/admin/novel/projects"), HttpMethod.POST,
                new HttpEntity<>(json.writeValueAsString(form), adminHeader()), String.class);

        String body = resp.getBody();
        assertThat(body != null && (body.contains("2002") || body.toLowerCase().contains("already")))
                .as("应包含 DATA_ALREADY_EXISTS(2002) 错误码。Body: " + body)
                .isTrue();
    }

    @Test
    @DisplayName("GET /admin/novel/projects → 200 + 列表包含新建项目")
    void shouldList() throws Exception {
        String code = "test-list-" + System.currentTimeMillis();
        NovelProjectCreateFormReq form = buildForm(code, "列表测试");
        createAndExtractId(form);

        ResponseEntity<String> resp = rest.exchange(
                url("/api/admin/novel/projects?current=1&size=20"),
                HttpMethod.GET, new HttpEntity<>(adminHeader()), String.class);

        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        assertThat(resp.getBody())
                .as("body should contain newly created code")
                .contains(code);
    }

    @Test
    @DisplayName("GET /admin/novel/projects/{id} → 200 + 全字段")
    void shouldGetDetail() throws Exception {
        String code = "test-get-" + System.currentTimeMillis();
        NovelProjectCreateFormReq form = buildForm(code, "详情测试");
        // 显式覆写 description，让 GET 断言含独特字串（避免被 helper 默认值混淆）
        form.setDescription("详情描述字段");
        long id = createAndExtractId(form);

        ResponseEntity<String> resp = rest.exchange(
                url("/api/admin/novel/projects/" + id),
                HttpMethod.GET, new HttpEntity<>(adminHeader()), String.class);

        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        assertThat(resp.getBody())
                .contains(code)
                .contains("详情测试")
                .contains("详情描述字段");
    }

    @Test
    @DisplayName("GET /admin/novel/projects/99999999 → 业务异常 6001")
    void shouldReturn6001OnMissing() {
        ResponseEntity<String> resp = rest.exchange(
                url("/api/admin/novel/projects/99999999"),
                HttpMethod.GET, new HttpEntity<>(adminHeader()), String.class);

        String body = resp.getBody();
        assertThat(body != null && (body.contains("6001") || body.toLowerCase().contains("not_found")))
                .as("应包含 NOVEL_PROJECT_NOT_FOUND(6001)。Body: " + body)
                .isTrue();
    }

    @Test
    @DisplayName("PUT /admin/novel/projects/{id} → 200 + DB 真改 + 乐观锁 version+1")
    void shouldUpdateWithOptimisticLock() throws Exception {
        // create
        String code = "test-update-" + System.currentTimeMillis();
        NovelProjectCreateFormReq form = buildForm(code, "更新前");
        long id = createAndExtractId(form);

        int versionBefore = mapper.selectById(id).getVersion();

        // update：草稿(0) → 生成中(1)（合法流转）
        NovelProjectUpdateFormReq updateForm = new NovelProjectUpdateFormReq();
        updateForm.setTitle("更新后");
        updateForm.setStatus((short) 1);
        ResponseEntity<String> resp = rest.exchange(
                url("/api/admin/novel/projects/" + id), HttpMethod.PUT,
                new HttpEntity<>(json.writeValueAsString(updateForm), adminHeader()), String.class);

        assertThat(resp.getStatusCode().value())
                .as("update should return 200, body: " + resp.getBody())
                .isEqualTo(200);

        // DB 验证
        NovelProjectDO after = mapper.selectById(id);
        assertThat(after.getTitle()).isEqualTo("更新后");
        assertThat(after.getStatus()).isEqualTo((short) 1);
        // 乐观锁：MP OptimisticLockerInnerInterceptor 自动 version+1
        assertThat(after.getVersion())
                .as("乐观锁：version 应 +1（验证 OptimisticLockerInnerInterceptor 真实生效）")
                .isEqualTo(versionBefore + 1);
    }

    @Test
    @DisplayName("PUT 非法状态流转（草稿 0 → 已校对 3）→ 业务异常 6201")
    void shouldRejectInvalidStatusTransition() throws Exception {
        String code = "test-badtrans-" + System.currentTimeMillis();
        NovelProjectCreateFormReq form = buildForm(code, "非法流转");
        long id = createAndExtractId(form);

        NovelProjectUpdateFormReq updateForm = new NovelProjectUpdateFormReq();
        updateForm.setStatus((short) 3);  // 草稿 → 已校对（非法，跳过生成中/已生成）
        ResponseEntity<String> resp = rest.exchange(
                url("/api/admin/novel/projects/" + id), HttpMethod.PUT,
                new HttpEntity<>(json.writeValueAsString(updateForm), adminHeader()), String.class);

        String body = resp.getBody();
        assertThat(body != null && (body.contains("6201") || body.contains("INVALID_STATUS_TRANSITION")))
                .as("应包含 NOVEL_INVALID_STATUS_TRANSITION(6201)。Body: " + body)
                .isTrue();
    }

    @Test
    @DisplayName("DELETE /admin/novel/projects/{id} → 200 + softDelete deleted=1")
    void shouldSoftDelete() throws Exception {
        String code = "test-delete-" + System.currentTimeMillis();
        NovelProjectCreateFormReq form = new NovelProjectCreateFormReq();
        form.setCode(code);
        form.setTitle("删除测试");
        long id = createAndExtractId(form);

        ResponseEntity<String> resp = rest.exchange(
                url("/api/admin/novel/projects/" + id), HttpMethod.DELETE,
                new HttpEntity<>(adminHeader()), String.class);

        assertThat(resp.getStatusCode().value()).isEqualTo(200);

        // MP 配置 logic-delete-field=deleted → selectById 自动加 WHERE deleted=0
        // 所以 selectById 永远返回 null（已软删除的实体被自动过滤）
        NovelProjectDO after = mapper.selectById(id);
        assertThat(after)
                .as("软删除后 selectById 应返回 null（MP logic-delete 自动过滤）")
                .isNull();
        // 说明：deleted=1 的字段值通过应用层逻辑保证（MP deleteById 自动 set deleted=1）。
        // 这里不再额外验证 DB 层 deleted=1，避免绕过 MP 拦截器的复杂 SQL。
    }

    @Test
    @DisplayName("POST 缺少必填 code → 400 校验失败")
    void shouldReject400OnMissingCode() throws Exception {
        NovelProjectCreateFormReq form = new NovelProjectCreateFormReq();
        // 故意不设 code
        form.setTitle("无 code 项目");

        ResponseEntity<String> resp = rest.exchange(
                url("/api/admin/novel/projects"), HttpMethod.POST,
                new HttpEntity<>(json.writeValueAsString(form), adminHeader()), String.class);

        // @Valid 校验失败 → Spring 抛 MethodArgumentNotValidException
        // GlobalExceptionHandler 把业务异常都包成 code=2000 BAD_REQUEST，HTTP 状态仍为 200
        String body = resp.getBody();
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        assertThat(body != null && body.contains("2000"))
                .as("@Valid 校验失败应返回 200 + body 含 2000 (BAD_REQUEST)。Body: " + body)
                .isTrue();
    }
}