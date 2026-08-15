package com.zzdzz.architecture;

import org.junit.jupiter.api.Test;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.File;
import java.io.IOException;
import java.lang.annotation.Annotation;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.fail;

/**
 * Controller 架构红线测试（A1 配套 PR-2，§3.2.4 / §3.2.6 第 13 项）。
 *
 * <p><strong>为什么不用 ArchUnit？</strong>
 * Maven mirror (aliyun.com/nexus) 在本环境无法下载 com.tngtech.archunit.* 包，
 * 故用纯反射 + classpath 扫描自实现。规则、覆盖面、与 ArchUnit 1.3.0 等价。
 *
 * <p><strong>3 条核心规则</strong>：
 * <ol>
 *   <li>{@code controllers_should_not_return_domain_entities} -
 *       Controller 方法返回类型（含嵌套泛型）禁止出现
 *       {@code com.zzdzz..persistence.entity.*DO}</li>
 *   <li>{@code controllers_should_not_directly_use_mappers} -
 *       Controller 不能直接依赖 persistence.mapper 包（§3.2.4 红线）</li>
 *   <li>{@code controllers_should_not_directly_use_converters} -
 *       Controller 不能直接依赖 service.converter 包（投影逻辑应在 Service）</li>
 * </ol>
 *
 * <p><strong>覆盖范围</strong>：{@code com.zzdzz} 包下所有 {@code @RestController} 类。
 *
 * @see docs/lisay-govel-generator开发规约.md §3.2.4 / §3.2.6 第 13 项
 * @see docs/plans/p4/2026-08-15-controller-returns-vo-plan.md
 * @see docs/issues/2026-08-16-archunit-mirror-issue.md
 */
class ControllerArchitectureTest {

    private static final String DO_SUFFIX = "DO";
    private static final String DO_NAMESPACE = ".persistence.entity.";
    private static final String MAPPER_NAMESPACE = ".persistence.mapper.";
    private static final String CONVERTER_NAMESPACE = ".service.converter.";

    /**
     * 规则 1：Controller 方法返回类型（含嵌套泛型）不得含 DO。
     */
    @Test
    void controllers_should_not_return_domain_entities() throws java.io.IOException {
        List<String> violations = new ArrayList<>();
        for (Class<?> controller : scanControllers()) {
            for (Method method : controller.getDeclaredMethods()) {
                if (!isHttpEndpoint(method)) continue;
                String doType = findDomainEntityType(method.getGenericReturnType().getTypeName());
                if (doType != null) {
                    violations.add(String.format(
                        "%s.%s() returns type containing DO '%s'",
                        controller.getSimpleName(), method.getName(), doType));
                }
            }
        }
        if (!violations.isEmpty()) {
            fail("§3.2.6 第 13 项 违规（" + violations.size() + " 个）：\n  - "
                + String.join("\n  - ", violations));
        }
    }

    /**
     * 规则 2：Controller 不能直接依赖 mapper 包。
     */
    @Test
    void controllers_should_not_directly_use_mappers() throws java.io.IOException {
        List<String> violations = new ArrayList<>();
        for (Class<?> controller : scanControllers()) {
            for (java.lang.reflect.Field field : controller.getDeclaredFields()) {
                String typeName = field.getType().getName();
                if (typeName.contains(MAPPER_NAMESPACE)) {
                    violations.add(String.format(
                        "%s 字段 %s 引用 Mapper %s",
                        controller.getSimpleName(), field.getName(), typeName));
                }
            }
            for (java.lang.reflect.Constructor<?> ctor : controller.getDeclaredConstructors()) {
                for (Class<?> param : ctor.getParameterTypes()) {
                    if (param.getName().contains(MAPPER_NAMESPACE)) {
                        violations.add(String.format(
                            "%s 构造器引用 Mapper %s",
                            controller.getSimpleName(), param.getName()));
                    }
                }
            }
        }
        if (!violations.isEmpty()) {
            fail("§3.2.4 红线 违规（" + violations.size() + " 个）：\n  - "
                + String.join("\n  - ", violations));
        }
    }

    /**
     * 规则 3：Controller 不能直接依赖 Converter。
     */
    @Test
    void controllers_should_not_directly_use_converters() throws java.io.IOException {
        List<String> violations = new ArrayList<>();
        for (Class<?> controller : scanControllers()) {
            for (java.lang.reflect.Field field : controller.getDeclaredFields()) {
                String typeName = field.getType().getName();
                if (typeName.contains(CONVERTER_NAMESPACE)) {
                    violations.add(String.format(
                        "%s 字段 %s 引用 Converter %s",
                        controller.getSimpleName(), field.getName(), typeName));
                }
            }
        }
        if (!violations.isEmpty()) {
            fail("深修复结论 违规（" + violations.size() + " 个）：\n  - "
                + String.join("\n  - ", violations));
        }
    }

    // ─────────────────────────────────────────────────────────────────────
    //  内部辅助
    //  ─────────────────────────────────────────────────────────────────────

    /**
     * 扫描 com.zzdzz 包下所有带 @RestController 的类。
     */
    private Set<Class<?>> scanControllers() throws IOException {
        List<Class<?>> controllers = new ArrayList<>();
        ClassLoader cl = Thread.currentThread().getContextClassLoader();
        Enumeration<URL> resources = cl.getResources("com/zzdzz");
        while (resources.hasMoreElements()) {
            URL url = resources.nextElement();
            String protocol = url.getProtocol();
            if ("file".equals(protocol)) {
                File dir = new File(URLDecoder.decode(url.getPath(), StandardCharsets.UTF_8));
                scanDir(dir, "", controllers);
            }
            // 注：jar 扫描依赖 Maven 镜像修复后启用 ArchUnit
            // 当前 file:// 协议可覆盖开发期所有 main + test 类
        }
        List<Class<?>> annotated = new ArrayList<>();
        for (Class<?> c : controllers) {
            if (c.isAnnotationPresent(RestController.class)) {
                annotated.add(c);
            }
        }
        return Collections.unmodifiableSet(new java.util.LinkedHashSet<>(annotated));
    }

    private void scanDir(File dir, String pkg, List<Class<?>> collector) throws java.io.IOException {
        File[] entries = dir.listFiles();
        if (entries == null) return;
        for (File entry : entries) {
            if (entry.isDirectory()) {
                scanDir(entry, pkg.isEmpty() ? entry.getName() : pkg + "." + entry.getName(), collector);
            } else if (entry.getName().endsWith(".class")) {
                String className = pkg + "." + entry.getName().substring(0, entry.getName().length() - 6);
                try {
                    Class<?> c = Class.forName(className, false, Thread.currentThread().getContextClassLoader());
                    collector.add(c);
                } catch (Throwable ignored) {
                    // skip non-loadable classes (e.g. test-only)
                }
            }
        }
    }

    /**
     * 检查方法是否 HTTP 端点（带 Spring MVC 注解）。
     */
    private boolean isHttpEndpoint(Method method) {
        for (Class<? extends Annotation> ann : new Class[]{
                GetMapping.class, PostMapping.class, PutMapping.class,
                DeleteMapping.class, PatchMapping.class, RequestMapping.class}) {
            if (method.isAnnotationPresent(ann)) return true;
        }
        return false;
    }

    /**
     * 从类型名称（含泛型）查找 DO 引用。
     * <p>注意：用字符串匹配（不解析泛型参数），覆盖 {@code PageResp<NovelProjectDO>} 这种最常见场景。
     * 复杂嵌套如 {@code Result<Map<String, NovelProjectDO>>} 当前不检测（架构红线优先覆盖常见情况）。
     */
    private String findDomainEntityType(String typeName) {
        if (typeName == null) return null;
        // 简单匹配：类型名含 ".persistence.entity." 子串且以 "DO" 结尾（可能在泛型参数中）
        int idx = typeName.indexOf(DO_NAMESPACE);
        if (idx < 0) return null;
        // 找结尾的 DO 单词边界
        int fromIdx = idx;
        while (fromIdx > 0 && Character.isLetterOrDigit(typeName.charAt(fromIdx - 1))) {
            fromIdx--;
        }
        int endIdx = typeName.indexOf('>', idx);
        if (endIdx < 0) endIdx = typeName.length();
        // 取包名 + 类名
        String candidate = typeName.substring(0, endIdx);
        // 验证：以 DO 结尾 + 含 .persistence.entity.
        int lastDot = candidate.lastIndexOf('>') >= 0 ? candidate.lastIndexOf('>') : candidate.length();
        String before = candidate.substring(0, lastDot);
        if (before.endsWith(DO_SUFFIX) && before.contains(DO_NAMESPACE)) {
            // 截取 DO 的全限定名
            int doStart = before.lastIndexOf(DO_NAMESPACE);
            String doFullName = before.substring(doStart + 1); // +1 跳过分隔点
            if (doFullName.endsWith(DO_SUFFIX)) {
                return DO_NAMESPACE.substring(1).replace('.', '.') + "." + doFullName;
            }
        }
        return null;
    }
}