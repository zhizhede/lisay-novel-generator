package com.zzdzz.ai.integration;

import com.zzdzz.ai.common.AiConstants;
import com.zzdzz.ai.persistence.entity.AiSkillDefinitionDO;
import com.zzdzz.ai.service.AiSkillDefinitionService;
import com.zzdzz.ai.skill.model.SkillDefinition;
import com.zzdzz.ai.skill.registry.SkillRegistry;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.jdbc.Sql;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 热加载端到端测试 —— <b>真数据真 DB</b>（缺陷 #4 修复验证）。
 *
 * <p>使用真实 PostgreSQL + 真实 {@link AiSkillDefinitionService}：
 * <ul>
 *   <li>每个测试前 {@code @Sql} 插入固定 test.reload 数据；</li>
 *   <li>测试中通过 Service 改 version，再调 {@link SkillRegistry#reload(String)}；</li>
 *   <li>每个测试后 {@code @Sql} 清理，避免污染。</li>
 * </ul>
 */
@SpringBootTest
@ActiveProfiles("test")
@Sql(scripts = "/sql/test-skill-seed.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
@Sql(scripts = "/sql/cleanup-test-data.sql", executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD)
@DisplayName("SkillRegistry 热加载（真实 DB）")
class HotReloadE2ETest {

    @Autowired SkillRegistry registry;
    @Autowired AiSkillDefinitionService service;

    @Test
    @DisplayName("registry.reloadAll() 真实加载 DB 中 ACTIVE 数据")
    void shouldLoadAllActiveFromRealDb() {
        registry.reloadAll();

        // 真实 DB：种子数据 novel.* + 测试数据 test.* 应至少 1 条 ACTIVE
        // （具体数量受测试间 cleanup 影响，但 reload 后 size > 0 是稳定断言）
        assertThat(registry.size())
                .as("registry.reloadAll 应从 DB 加载至少 1 条 ACTIVE skill")
                .isGreaterThanOrEqualTo(1);
    }

    @Test
    @DisplayName("改 DB version 1→99 → reload → 缓存命中 v99（缺陷 #4 修复）")
    void shouldHotReloadAfterDbUpdate() {
        // 1. 初始 reload
        registry.reloadAll();
        assertThat(registry.getRequired("test.reload").getVersion()).isEqualTo(1);

        // 2. 真实 DB update（用真 Service）
        AiSkillDefinitionDO def = service.findByCode("test.reload").orElseThrow();
        def.setCacheVersion(99);
        service.updateByCodeSafe(def);

        // 3. 触发 reload（不重启服务）
        boolean ok = registry.reload("test.reload");

        // 4. 断言：缓存立即反映 DB 变更
        assertThat(ok).isTrue();
        assertThat(registry.getRequired("test.reload").getVersion()).isEqualTo(99);
    }

    @Test
    @DisplayName("DB status ACTIVE→DISABLED → reload → 缓存移除")
    void shouldRemoveOnDisabledAfterReload() {
        registry.reloadAll();
        assertThat(registry.size()).isGreaterThanOrEqualTo(9);

        // 真实 DB 改 DISABLED
        AiSkillDefinitionDO def = service.findByCode("test.disabled").orElseThrow();
        def.setStatus(AiConstants.SKILL_STATUS_DISABLED_NUMERIC);
        def.setCacheVersion(2);
        service.updateByCodeSafe(def);

        boolean ok = registry.reload("test.disabled");

        // 缓存应移除
        assertThat(ok).isFalse();
        assertThat(registry.listCodes()).doesNotContain("test.disabled");
    }

    @Test
    @DisplayName("DB 删除记录 → reload → 缓存移除")
    void shouldRemoveOnAbsentAfterReload() {
        registry.reloadAll();
        assertThat(registry.listCodes()).contains("test.gone");

        // 真实 DB 删除
        service.removeById(service.findByCode("test.gone").orElseThrow().getId());

        boolean ok = registry.reload("test.gone");

        assertThat(ok).isFalse();
        assertThat(registry.listCodes()).doesNotContain("test.gone");
    }

    @Test
    @DisplayName("systemPrompt 修改：reload 后下次调用拿新 prompt")
    void shouldPickUpPromptChange() {
        registry.reloadAll();
        assertThat(registry.getRequired("test.prompt").getSystemPrompt()).isEqualTo("p");

        // 真实 DB 修改 prompt
        AiSkillDefinitionDO def = service.findByCode("test.prompt").orElseThrow();
        def.setSystemPrompt("New Prompt via real DB");
        def.setCacheVersion(2);
        service.updateByCodeSafe(def);

        registry.reload("test.prompt");

        SkillDefinition after = registry.getRequired("test.prompt");
        assertThat(after.getSystemPrompt()).isEqualTo("New Prompt via real DB");
        assertThat(after.getVersion()).isEqualTo(2);
    }

    @Test
    @DisplayName("不存在的 code → getRequired 抛 AI_CONFIG_SKILL_NOT_FOUND")
    void shouldThrowOnMissingSkill() {
        registry.reloadAll();

        org.assertj.core.api.Assertions.assertThatThrownBy(
                () -> registry.getRequired("nonexistent.skill"))
                .isInstanceOf(com.zzdzz.common.exception.BizException.class);
    }
}
