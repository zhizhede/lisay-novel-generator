package com.zzdzz.ai.skill.registry;

import com.zzdzz.ai.common.AiConstants;
import com.zzdzz.ai.persistence.entity.AiSkillDefinitionDO;
import com.zzdzz.ai.service.AiSkillDefinitionService;
import com.zzdzz.ai.skill.model.SkillDefinition;
import com.zzdzz.common.exception.BizException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * SkillRegistry 单元测试（Registry 模式 + 校验报告缺陷 #4 热加载修复验证）。
 */
@DisplayName("SkillRegistry 注册器")
class SkillRegistryTest {

    private AiSkillDefinitionDO newPo(String code, short status, int version) {
        AiSkillDefinitionDO po = new AiSkillDefinitionDO();
        po.setCode(code);
        po.setName("name-" + code);
        po.setDescription("desc-" + code);
        po.setSystemPrompt("prompt-" + code);
        po.setStatus(status);
        po.setCacheVersion(version);
        po.setEnableRag(false);
        po.setMaxToolLoop(3);
        return po;
    }

    private SkillRegistry newRegistry(AiSkillDefinitionService svc) {
        return new SkillRegistry(svc);
    }

    @Test
    @DisplayName("reloadAll：DB 中 ACTIVE → 进入缓存")
    void shouldLoadAllActive() {
        AiSkillDefinitionService svc = mock(AiSkillDefinitionService.class);
        // 实际 listActive() 只返回 ACTIVE 状态的 skill（DISABLED 已被 SQL 过滤）
        when(svc.listActive()).thenReturn(List.of(
                newPo("novel.outline", AiConstants.SKILL_STATUS_ACTIVE_NUMERIC, 1),
                newPo("novel.chapter", AiConstants.SKILL_STATUS_ACTIVE_NUMERIC, 2)
        ));

        SkillRegistry reg = newRegistry(svc);
        reg.reloadAll();

        assertThat(reg.size()).isEqualTo(2);
        assertThat(reg.listCodes()).containsExactlyInAnyOrder("novel.outline", "novel.chapter");
    }

    @Test
    @DisplayName("getRequired：命中 → 返回 SkillDefinition")
    void shouldGetRequiredWhenExists() {
        AiSkillDefinitionService svc = mock(AiSkillDefinitionService.class);
        when(svc.listActive()).thenReturn(List.of(
                newPo("novel.outline", AiConstants.SKILL_STATUS_ACTIVE_NUMERIC, 1)));
        SkillRegistry reg = newRegistry(svc);
        reg.reloadAll();

        SkillDefinition def = reg.getRequired("novel.outline");
        assertThat(def.getCode()).isEqualTo("novel.outline");
        assertThat(def.getName()).isEqualTo("name-novel.outline");
        assertThat(def.getSystemPrompt()).isEqualTo("prompt-novel.outline");
        assertThat(def.getVersion()).isEqualTo(1);
    }

    @Test
    @DisplayName("getRequired：未命中 → AI_CONFIG_SKILL_NOT_FOUND")
    void shouldThrowOnMissing() {
        AiSkillDefinitionService svc = mock(AiSkillDefinitionService.class);
        when(svc.listActive()).thenReturn(List.of());
        SkillRegistry reg = newRegistry(svc);
        reg.reloadAll();

        assertThatThrownBy(() -> reg.getRequired("nonexistent"))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("不存在");
    }

    @Test
    @DisplayName("reload(code)：DB 中存在且 ACTIVE → 更新缓存（缺陷 #4 修复）")
    void shouldHotReloadActiveSkill() {
        AiSkillDefinitionService svc = mock(AiSkillDefinitionService.class);
        when(svc.listActive()).thenReturn(List.of(
                newPo("novel.outline", AiConstants.SKILL_STATUS_ACTIVE_NUMERIC, 1)));
        SkillRegistry reg = newRegistry(svc);
        reg.reloadAll();

        // Admin 改了 DB，version 从 1 → 99
        when(svc.findByCode("novel.outline"))
                .thenReturn(Optional.of(newPo("novel.outline", AiConstants.SKILL_STATUS_ACTIVE_NUMERIC, 99)));

        boolean ok = reg.reload("novel.outline");
        assertThat(ok).isTrue();
        assertThat(reg.getRequired("novel.outline").getVersion()).isEqualTo(99);
    }

    @Test
    @DisplayName("reload(code)：DB 中状态为 DISABLED → 从缓存移除")
    void shouldRemoveOnDisabled() {
        AiSkillDefinitionService svc = mock(AiSkillDefinitionService.class);
        when(svc.listActive()).thenReturn(List.of(
                newPo("novel.outline", AiConstants.SKILL_STATUS_ACTIVE_NUMERIC, 1)));
        SkillRegistry reg = newRegistry(svc);
        reg.reloadAll();
        assertThat(reg.size()).isEqualTo(1);

        when(svc.findByCode("novel.outline"))
                .thenReturn(Optional.of(newPo("novel.outline", AiConstants.SKILL_STATUS_DISABLED_NUMERIC, 2)));

        boolean ok = reg.reload("novel.outline");
        assertThat(ok).isFalse();
        assertThat(reg.size()).isEqualTo(0);
    }

    @Test
    @DisplayName("reload(code)：DB 中不存在 → 从缓存移除 + 返回 false")
    void shouldRemoveOnAbsent() {
        AiSkillDefinitionService svc = mock(AiSkillDefinitionService.class);
        when(svc.listActive()).thenReturn(List.of(
                newPo("novel.outline", AiConstants.SKILL_STATUS_ACTIVE_NUMERIC, 1)));
        SkillRegistry reg = newRegistry(svc);
        reg.reloadAll();

        when(svc.findByCode("novel.outline")).thenReturn(Optional.empty());

        boolean ok = reg.reload("novel.outline");
        assertThat(ok).isFalse();
        assertThat(reg.size()).isEqualTo(0);
    }

    @Test
    @DisplayName("listCodes：返回排序后的 code 列表")
    void shouldListSortedCodes() {
        AiSkillDefinitionService svc = mock(AiSkillDefinitionService.class);
        when(svc.listActive()).thenReturn(List.of(
                newPo("z.last", AiConstants.SKILL_STATUS_ACTIVE_NUMERIC, 1),
                newPo("a.first", AiConstants.SKILL_STATUS_ACTIVE_NUMERIC, 1),
                newPo("m.middle", AiConstants.SKILL_STATUS_ACTIVE_NUMERIC, 1)));
        SkillRegistry reg = newRegistry(svc);
        reg.reloadAll();

        assertThat(reg.listCodes()).containsExactly("a.first", "m.middle", "z.last");
    }

    @Test
    @DisplayName("size：缓存条目数")
    void shouldReturnCacheSize() {
        AiSkillDefinitionService svc = mock(AiSkillDefinitionService.class);
        when(svc.listActive()).thenReturn(List.of(
                newPo("s1", AiConstants.SKILL_STATUS_ACTIVE_NUMERIC, 1),
                newPo("s2", AiConstants.SKILL_STATUS_ACTIVE_NUMERIC, 1)));
        SkillRegistry reg = newRegistry(svc);
        reg.reloadAll();
        assertThat(reg.size()).isEqualTo(2);
    }
}