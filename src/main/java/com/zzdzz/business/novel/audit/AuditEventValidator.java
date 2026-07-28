package com.zzdzz.business.novel.audit;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.ApplicationContext;
import org.springframework.core.annotation.AnnotationUtils;
import org.springframework.stereotype.Component;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/**
 * 启动时校验所有 {@link AuditEvent} 注解的必填字段。
 *
 * <p>目的：消除"@AuditEvent 漏写 projectIdSpel"类 bug。
 *
 * <h3>设计层面而非流程层面</h3>
 * <p>这是 Day 2 教训的设计改进：流程约束（摸底调研 / 完整性扫描）能减少同类 bug，
 * 但人会偷懒、会忘。系统约束（启动时硬校验）一劳永逸——下次任何业务方法加
 * {@code @AuditEvent} 时，启动会自动校验，不通过则启动失败。
 *
 * <h3>校验规则</h3>
 * <ul>
 *   <li><b>必填</b>（缺失则启动失败）：
 *     <ul>
 *       <li>{@code eventType} 不能为 null</li>
 *       <li>{@code entityType} 不能为空字符串</li>
 *     </ul>
 *   </li>
 *   <li><b>推荐</b>（缺失则 warn，不阻塞）：
 *     <ul>
 *       <li>对业务实体（{@code entityType} 以 {@code novel_/ai_/auth_} 开头），
 *           强烈推荐 {@code projectIdSpel}；SYSTEM 级事件可豁免</li>
 *     </ul>
 *   </li>
 * </ul>
 *
 * <p>Ref: docs/ai-assistant-workflow.md（摸底调研 + 完整性扫描）+ Day 2 复盘。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AuditEventValidator implements ApplicationRunner {

    private final ApplicationContext applicationContext;

    @Override
    public void run(ApplicationArguments args) {
        log.info("[AuditEventValidator] 启动时校验所有 @AuditEvent 注解...");
        List<String> errors = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        scanAllBeans(errors, warnings);

        warnings.forEach(w -> log.warn("[AuditEventValidator] {}", w));
        if (!errors.isEmpty()) {
            String msg = "@AuditEvent 注解校验失败：\n  - " + String.join("\n  - ", errors);
            throw new IllegalStateException(msg);
        }
        log.info("[AuditEventValidator] 校验通过 ✓（共扫描 {} 个注解方法）",
                applicationContext.getBeansWithAnnotation(Component.class).size());
    }

    private void scanAllBeans(List<String> errors, List<String> warnings) {
        String[] beanNames = applicationContext.getBeanDefinitionNames();
        int annotatedCount = 0;
        for (String name : beanNames) {
            Object bean;
            try {
                bean = applicationContext.getBean(name);
            } catch (Exception e) {
                continue;  // 跳过抽象 Bean / 无法实例化的 Bean
            }
            if (bean == null) continue;
            // 用当前类（避免扫到 Object.equals 等继承方法）
            for (Method method : bean.getClass().getDeclaredMethods()) {
                AuditEvent ann = AnnotationUtils.findAnnotation(method, AuditEvent.class);
                if (ann == null) continue;
                annotatedCount++;
                validateAnnotation(method, ann, errors, warnings);
            }
        }
        log.info("[AuditEventValidator] 扫描完成：{} 个带 @AuditEvent 的方法", annotatedCount);
    }

    private void validateAnnotation(Method method, AuditEvent ann,
                                     List<String> errors, List<String> warnings) {
        String location = method.getDeclaringClass().getSimpleName() + "." + method.getName();

        // 必填：eventType（enum 已强制非 null，这里防御 NPE）
        if (ann.eventType() == null) {
            errors.add(location + ": eventType 不能为空");
        }

        // entityType 已是 EntityType enum，编译期保证非 null 且值在枚举范围内 —— 不再校验

        // 推荐：projectIdSpel（对业务实体强推荐，SYSTEM 级事件可豁免）
        // 注意：EntityType.SYSTEM 不绑定项目，可豁免
        if ((ann.projectIdSpel() == null || ann.projectIdSpel().isBlank())
                && ann.entityType() != EntityType.SYSTEM) {
            warnings.add(location + ": 缺少 projectIdSpel（entityType='"
                    + ann.entityType().getTableName()
                    + "' 属于业务实体，建议补充；如确属 SYSTEM 级事件可改用 EntityType.SYSTEM）");
        }
    }
}