package com.zzdzz.common.init;

import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.util.StreamUtils;

import java.nio.charset.StandardCharsets;

/**
 * SQL 启动期 Runner（P2 Day 1 补漏，2026-08-13）。
 *
 * <p>补漏背景：{@code init-145-my-chapter-outline-crud-permissions.sql} 是
 * ClientNovelChapterOutlineController 4 个 CRUD 端点的权限码脚本，
 * Spring Boot 启动时不会自动跑（不像 schema.sql/data.sql 那样的自动机制）。
 * 但部署到新环境时 init-145 没运行会让 {@code :create / :update / :delete} 端点全部 403。
 *
 * <p>方案：监听 {@link ApplicationReadyEvent}，如果 {@code sys_client_permission}
 * 表中缺少 {@code novel:my-chapter-outline:create}，则执行 init-145 脚本（幂等）。
 * 这样既不会重复跑（DO $$ ON CONFLICT DO NOTHING + NOT EXISTS），
 * 也无需修改部署脚本。
 *
 * <p>设计取舍：
 * <ul>
 *   <li>使用 {@link EventListener} 而非 {@link PostConstruct}，避免阻塞启动（SQL 失败不致命）</li>
 *   <li>每条 init 脚本独立 try/catch，单条失败不阻塞后续</li>
 *   <li>用 {@code sys_client_permission.code = 'novel:my-chapter-outline:create'} 作为检查点（轻量）</li>
 * </ul>
 *
 * @author novel-generator
 * @since P2 Day 1 (2026-08-13)
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SqlStartupRunner {

    private final JdbcTemplate jdbcTemplate;

    @EventListener(ApplicationReadyEvent.class)
    public void runPendingInitScripts() {
        // 仅跑 init-145 即可（其他 init-* 已通过部署脚本 + 测试夹具保证存在）。
        if (isPermissionMissing("novel:my-chapter-outline:create")) {
            log.info("[SqlStartupRunner] 检测到 init-145 未跑，开始执行 my-chapter-outline CRUD 权限码脚本...");
            try {
                String sql = readClasspathScript("db/init/init-145-my-chapter-outline-crud-permissions.sql");
                jdbcTemplate.execute(sql);
                log.info("[SqlStartupRunner] init-145 已执行完毕");
            } catch (Exception e) {
                log.warn("[SqlStartupRunner] init-145 执行失败（不影响启动）：", e);
            }
        } else {
            log.info("[SqlStartupRunner] init-145 已生效，无需重跑");
        }
        // 验证：打印当前 USER/VIP 角色绑定的 chapter-outline 权限
        log.info("[SqlStartupRunner] 验证当前 my-chapter-outline 权限绑定:");
        try {
            jdbcTemplate.query(
                "SELECT p.code AS perm_code, r.code AS role_code "
              + "FROM sys_client_permission p "
              + "JOIN sys_client_role_permission rp ON rp.permission_id=p.id "
              + "JOIN sys_client_role r ON r.id=rp.role_id "
              + "WHERE p.code LIKE 'novel:my-chapter-outline:%' AND p.deleted=0 AND rp.deleted=0 AND r.deleted=0 "
              + "ORDER BY p.code, r.code",
                rs -> {
                    String pc = rs.getString("perm_code");
                    String rc = rs.getString("role_code");
                    log.info("[SqlStartupRunner]   role={}  perm={}", rc, pc);
                });
        } catch (Exception e) {
            log.warn("[SqlStartupRunner] 验证失败：", e);
        }
    }

    private boolean isPermissionMissing(String code) {
        try {
            Integer cnt = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM sys_client_permission WHERE code = ? AND deleted = 0",
                Integer.class, code);
            return cnt == null || cnt == 0;
        } catch (Exception e) {
            log.debug("[SqlStartupRunner] 查询失败，跳过检查: {}", e.getMessage());
            return false; // 查询失败保守处理：不当成缺失，避免重跑
        }
    }

    private String readClasspathScript(String path) throws Exception {
        try (var is = new ClassPathResource(path).getInputStream()) {
            return StreamUtils.copyToString(is, StandardCharsets.UTF_8);
        }
    }
}