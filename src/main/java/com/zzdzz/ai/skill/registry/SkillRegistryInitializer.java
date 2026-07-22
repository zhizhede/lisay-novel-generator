package com.zzdzz.ai.skill.registry;

import com.zzdzz.ai.common.AiModuleInfo;
import com.zzdzz.ai.llm.router.ModelRouter;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * SkillRegistry + ModelRouter 启动期初始化器。
 *
 * <p><b>执行顺序</b>（@Order 控制）：
 * <ol>
 *   <li>{@code @PostConstruct}: ModelRouter.init()（依赖 yml，必须先于 Registry）</li>
 *   <li>{@code ApplicationReadyEvent}: SkillRegistry.reloadAll()（依赖 DB）</li>
 * </ol>
 *
 * <p>DEEP：为什么分两步？
 * 答：{@code @PostConstruct} 阶段 DataSource 未必就绪；用 {@code ApplicationReadyEvent}
 *     确保 DB 已连接。
 */
@Slf4j
@Component
@RequiredArgsConstructor
@Order(0)
public class SkillRegistryInitializer {

    private final SkillRegistry registry;
    private final ModelRouter modelRouter;

    @PostConstruct
    public void initModelRouter() {
        try {
            modelRouter.init();
            log.info("[{}] ModelRouter 初始化完成", AiModuleInfo.MODULE_NAME);
        } catch (Exception e) {
            log.error("[{}] ModelRouter 初始化失败（继续启动）: {}",
                    AiModuleInfo.MODULE_NAME, e.getMessage(), e);
        }
    }

    @EventListener(ApplicationReadyEvent.class)
    public void reloadSkillsOnStartup() {
        try {
            registry.reloadAll();
            log.info("[{}] SkillRegistry 启动加载完成: total={}",
                    AiModuleInfo.MODULE_NAME, registry.size());
        } catch (Exception e) {
            log.error("[{}] SkillRegistry 启动加载失败（继续启动）: {}",
                    AiModuleInfo.MODULE_NAME, e.getMessage(), e);
        }
    }
}
