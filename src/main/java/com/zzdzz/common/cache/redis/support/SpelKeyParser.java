package com.zzdzz.common.cache.redis.support;

import com.zzdzz.common.context.UserContext;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeansException;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationContextAware;
import org.springframework.context.expression.BeanFactoryResolver;
import org.springframework.expression.EvaluationContext;
import org.springframework.expression.Expression;
import org.springframework.expression.ExpressionParser;
import org.springframework.expression.ParseException;
import org.springframework.expression.spel.standard.SpelExpressionParser;
import org.springframework.expression.spel.support.StandardEvaluationContext;
import org.springframework.stereotype.Component;

import java.lang.reflect.Method;
import java.util.concurrent.ConcurrentHashMap;

/**
 * SpEL Key 解析工具（P3 V2 基建，2026-07-30）。
 *
 * <p><b>能力</b>：
 * <ul>
 *   <li>解析方法参数的 SpEL 表达式（如 {@code "#uid + ':' + #sessionId"}）</li>
 *   <li>注入特殊变量（{@code #uid} → 当前用户 id）</li>
 *   <li>支持 bean 引用解析（{@code "@userService.loadProfile(#userId)"}，用于 loader）</li>
 *   <li>Expression 缓存（避免重复 parse）</li>
 * </ul>
 *
 * <p><b>注入的 Context 变量</b>：
 * <ul>
 *   <li>{@code #<paramName>}：方法形参名（按参数索引也行：{@code p0}, {@code p1}）</li>
 *   <li>{@code #uid}：当前用户 id（来自 {@link UserContext}）</li>
 *   <li>{@code @beanName}：Spring bean（仅 loader 表达式需要，普通 key 表达式不需要）</li>
 * </ul>
 *
 * @author novel-generator
 */
@Slf4j
@Component
public class SpelKeyParser implements ApplicationContextAware {

    private static final ExpressionParser PARSER = new SpelExpressionParser();
    private static final ConcurrentHashMap<String, Expression> EXPR_CACHE = new ConcurrentHashMap<>();

    /** bean 解析器（处理 "@beanName" 形式）。 */
    private BeanFactoryResolver beanResolver;

    @Override
    public void setApplicationContext(ApplicationContext applicationContext) throws BeansException {
        this.beanResolver = new BeanFactoryResolver(applicationContext);
    }

    /**
     * 解析 SpEL → 字符串 key。
     *
     * @param spel     SpEL 表达式（如 {@code "#uid + ':' + #sessionId"}）
     * @param method   目标方法（用于参数名解析）
     * @param args     方法实参
     * @return 拼出的 key 字符串；解析失败抛 IllegalArgumentException
     */
    public String parseKey(String spel, Method method, Object[] args) {
        EvaluationContext ctx = buildContext(method, args, false);
        Object result = parse(spel).getValue(ctx);
        return result == null ? null : result.toString();
    }

    /**
     * 解析 SpEL → 任意对象（loader 用，可调用 bean method）。
     *
     * @param spel     SpEL 表达式（如 {@code "@userService.loadProfile(#userId)"}）
     * @param method   目标方法
     * @param args     方法实参
     * @return 表达式计算结果
     */
    public Object parseValue(String spel, Method method, Object[] args) {
        EvaluationContext ctx = buildContext(method, args, true);
        return parse(spel).getValue(ctx);
    }

    /**
     * 评估 unless 条件（{@code #result} = proceed() 返回值）。
     *
     * @param spel   unless SpEL（如 {@code "#result == null || #result.isEmpty()"}）
     * @param result proceed() 结果
     * @return true → 不缓存
     */
    public boolean evalUnless(String spel, Object result) {
        if (spel == null || spel.isEmpty()) return false;
        StandardEvaluationContext ctx = new StandardEvaluationContext();
        ctx.setVariable("result", result);
        Boolean r = parse(spel).getValue(ctx, Boolean.class);
        return Boolean.TRUE.equals(r);
    }

    // ==================== 内部 ====================

    private EvaluationContext buildContext(Method method, Object[] args, boolean withBeanResolver) {
        StandardEvaluationContext ctx = new StandardEvaluationContext();
        // 1. 参数注入
        if (args != null && method != null) {
            String[] paramNames = discoverParamNames(method);
            for (int i = 0; i < paramNames.length && i < args.length; i++) {
                ctx.setVariable(paramNames[i], args[i]);
                ctx.setVariable("p" + i, args[i]);
            }
        }
        // 2. 特殊变量 #uid
        try {
            Long uid = UserContext.getUserId();
            ctx.setVariable("uid", uid);
        } catch (Exception ignore) {
            // UserContext 可能未就绪（系统任务），不阻塞
            ctx.setVariable("uid", null);
        }
        // 3. bean resolver（仅 loader 需要，普通 key 表达式不需要）
        if (withBeanResolver && beanResolver != null) {
            ctx.setBeanResolver(beanResolver);
        }
        return ctx;
    }

    private static Expression parse(String spel) {
        if (spel == null || spel.isEmpty()) {
            throw new IllegalArgumentException("SpEL expression is empty");
        }
        return EXPR_CACHE.computeIfAbsent(spel, s -> {
            try {
                return PARSER.parseExpression(s);
            } catch (ParseException e) {
                throw new IllegalArgumentException("Invalid SpEL: " + s, e);
            }
        });
    }

    /**
     * 参数名解析：优先用 Spring 的 {@code DefaultParameterNameDiscoverer}（-parameters 编译时启用），
     * 否则回退 {@code p0}, {@code p1} 形式。
     */
    private static String[] discoverParamNames(Method method) {
        org.springframework.core.DefaultParameterNameDiscoverer discoverer =
                new org.springframework.core.DefaultParameterNameDiscoverer();
        String[] names = discoverer.getParameterNames(method);
        if (names != null) return names;
        // 兜底：用 p0, p1
        String[] fallback = new String[method.getParameterCount()];
        for (int i = 0; i < fallback.length; i++) fallback[i] = "p" + i;
        return fallback;
    }
}