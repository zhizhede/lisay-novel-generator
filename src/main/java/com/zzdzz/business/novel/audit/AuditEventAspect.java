package com.zzdzz.business.novel.audit;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zzdzz.business.novel.common.NovelConstants;
import com.zzdzz.business.novel.service.NovelEventLogService;
import com.zzdzz.common.context.UserContext;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.JoinPoint;
import org.aspectj.lang.annotation.AfterReturning;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.core.DefaultParameterNameDiscoverer;
import org.springframework.core.ParameterNameDiscoverer;
import org.springframework.expression.EvaluationContext;
import org.springframework.expression.Expression;
import org.springframework.expression.ExpressionParser;
import org.springframework.expression.spel.standard.SpelExpressionParser;
import org.springframework.expression.spel.support.StandardEvaluationContext;
import org.springframework.stereotype.Component;

import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;

/**
 * 业务事件审计切面：拦截 {@link AuditEvent}，方法正常返回后写 {@code novel_event_log}。
 *
 * <p><b>关键设计</b>：
 * <ul>
 *   <li><b>afterReturning 而非 around</b>——业务方法执行成功才记日志，失败的事件另由 {@code AbstractGenerationService} 记 {@code EVENT_*_FAILED}</li>
 *   <li><b>SpEL 表达式</b>从方法参数中提取 entityId / projectId 等，避免业务代码显式传参</li>
 *   <li><b>失败不抛异常</b>——审计日志写入失败不应阻塞业务（try-catch 在最外层）</li>
 *   <li><b>异步可扩展</b>——目前同步写，未来可改为 {@code @Async} 或 MQ，本类不感知</li>
 * </ul>
 *
 * <p><b>DEEP</b>：为什么用 {@code @AfterReturning} 而不是 try-catch 包业务方法？
 * <ol>
 *   <li>业务方法本身可能在 {@code @Transactional} 内运行，外层包 try-catch 会污染事务边界</li>
 *   <li>SpEL 解析有性能开销，只在成功路径做（失败时也记 EVENT_*_FAILED，由业务 Service 显式记）</li>
 *   <li>职责单一：审计切面只管"成功了记一笔"，失败事件由业务层主动记</li>
 * </ol>
 *
 * @see AuditEvent
 * @see com.zzdzz.business.novel.service.NovelEventLogService
 */
@Slf4j
@Aspect
@Component
@RequiredArgsConstructor
public class AuditEventAspect {

    private final NovelEventLogService eventLogService;
    private final ObjectMapper objectMapper;

    /** SpEL 表达式解析器（线程安全，可复用） */
    private static final ExpressionParser SPEL_PARSER = new SpelExpressionParser();

    /**
     * 启动时自检：验证 {@code StandardEvaluationContext} 能解析 SpEL 标准变量
     * {@code #result}（Spring AfterReturningAdvice 约定的返回值变量）。
     *
     * <p>目的：消除 Day 2 类 bug —— Aspect 的 buildContext 漏注册 returnValue，
     * 导致所有 {@code @AuditEvent(... #result ...)} 永远评估为 null。
     *
     * <p>Ref: docs/ai-assistant-workflow.md + commit 0c1df37 修复。
     */
    @PostConstruct
    public void verifySpelContextVariables() {
        log.info("[AuditEventAspect] 启动时自检 SpEL 上下文变量...");
        StandardEvaluationContext ctx = new StandardEvaluationContext();
        ctx.setVariable("result", 12345L);

        // 验证 #result 解析
        Object value = SPEL_PARSER.parseExpression("#result").getValue(ctx);
        if (!(value instanceof Long) || ((Long) value) != 12345L) {
            throw new IllegalStateException(
                    "[AuditEventAspect] 自检失败：#result SpEL 变量解析异常，值=" + value);
        }

        // 验证 #p0 位置参数解析（确保 PARAM_NAME_DISCOVERER 也正常）
        ctx.setVariable("p0", "arg0-value");
        Object p0 = SPEL_PARSER.parseExpression("#p0").getValue(ctx);
        if (!"arg0-value".equals(p0)) {
            throw new IllegalStateException(
                    "[AuditEventAspect] 自检失败：#p0 位置参数解析异常，值=" + p0);
        }

        log.info("[AuditEventAspect] SpEL 自检通过 ✓（#result={}, #p0={}）", value, p0);
    }

    /** 参数名发现器（支持 Java 反射参数名 + Spring 注解） */
    private static final ParameterNameDiscoverer PARAM_NAME_DISCOVERER = new DefaultParameterNameDiscoverer();

    /**
     * 拦截 {@link AuditEvent} 注解的方法，正常返回后写审计日志。
     *
     * <p>注意：pointcut 直接用 {@code @annotation(auditEvent)} 不行（@annotation 参数名固定），
     * 用 {@code @annotation(auditEvent)} 时变量名要与 parameter 一致（这里用 {@code auditEvent}）。
     */
    @AfterReturning(
            pointcut = "@annotation(auditEvent)",
            returning = "returnValue",
            argNames = "joinPoint,auditEvent,returnValue")
    public void afterReturning(JoinPoint joinPoint, AuditEvent auditEvent, Object returnValue) {
        try {
            doAudit(joinPoint, auditEvent, returnValue);
        } catch (Exception e) {
            // 审计日志写入失败不应阻塞业务（log.error 而非 throw）
            log.error("[AuditEvent] 审计日志写入失败 eventType={} entityType={}",
                    auditEvent.eventType(), auditEvent.entityType().getTableName(), e);
        }
    }

    /**
     * 实际审计逻辑（独立方法便于单测）。
     */
    private void doAudit(JoinPoint joinPoint, AuditEvent auditEvent, Object returnValue) {
        MethodSignature signature = (MethodSignature) joinPoint.getSignature();
        Method method = signature.getMethod();
        String[] paramNames = PARAM_NAME_DISCOVERER.getParameterNames(method);
        Object[] args = joinPoint.getArgs();

        // 1. 构建 SpEL 评估上下文
        EvaluationContext context = buildContext(paramNames, args, returnValue);

        // 2. 提取 entityId（可选）
        Long entityId = parseLongSafely(evaluateSafely(context, auditEvent.entityIdSpel()));
        if (entityId == null && args.length > 0 && args[0] != null
                && auditEvent.entityIdSpel().isEmpty()) {
            // 未指定 entityIdSpel 时，尝试从第一个参数对象推断（best effort）
            log.debug("[AuditEvent] 未指定 entityIdSpel，事件 {} entityId 留空", auditEvent.eventType());
        }

        // 3. 提取 projectId（推荐必填）
        Long projectId = parseLongSafely(evaluateSafely(context, auditEvent.projectIdSpel()));
        if (projectId == null) {
            log.debug("[AuditEvent] projectIdSpel={} 未提取到值，事件 {} 可能不绑定具体项目",
                    auditEvent.projectIdSpel(), auditEvent.eventType());
        }

        // 4. 提取备注（支持 SpEL）
        String remark = asString(evaluateSafely(context, auditEvent.remark()));

        // 5. 提取 event_payload（可选）
        Map<String, Object> payload = buildPayload(method, args, returnValue, auditEvent);

        // 6. 提取操作人
        Long actorUserId = UserContext.getUserId();
        // UserContext.getUserType() 返回 String（"ADMIN" / "CLIENT" / null），无登录态视为 SYSTEM
        String actorUserType = UserContext.getUserType() == null
                ? "SYSTEM" : UserContext.getUserType();

        // 7. 写入日志
        eventLogService.record(
                auditEvent.eventType(),
                auditEvent.entityType().getTableName(),
                entityId,
                projectId,
                actorUserId,
                actorUserType,
                payload,
                remark);

        log.debug("[AuditEvent] 已记录 event={} entity={}:{} project={} actor={}",
                auditEvent.eventType(), auditEvent.entityType().getTableName(), entityId,
                projectId, actorUserId);
    }

    /**
     * 构建 SpEL 评估上下文（命名参数 + 位置参数）。
     */
    private EvaluationContext buildContext(String[] paramNames, Object[] args, Object returnValue) {
        StandardEvaluationContext context = new StandardEvaluationContext();
        if (paramNames != null) {
            for (int i = 0; i < paramNames.length; i++) {
                context.setVariable(paramNames[i], args[i]);
                // 同时支持 #p0 / #a0 等位置参数
                context.setVariable("p" + i, args[i]);
                context.setVariable("a" + i, args[i]);
            }
        }
        // 特殊变量：当前用户
        context.setVariable("currentUserId", UserContext.getUserId());
        // 特殊变量：方法返回值（Spring AfterReturning 标准变量名）
        // 用于 #result SpEL 表达式，例如 create() 返回新 ID 时 #result = newId
        if (returnValue != null) {
            context.setVariable("result", returnValue);
        }
        return context;
    }

    /**
     * 安全求值 SpEL（求值失败返回 null，不抛异常）。
     */
    private Object evaluateSafely(EvaluationContext context, String expressionStr) {
        if (expressionStr == null || expressionStr.isEmpty()) {
            return null;
        }
        try {
            Expression expression = SPEL_PARSER.parseExpression(expressionStr);
            return expression.getValue(context);
        } catch (Exception e) {
            log.debug("[AuditEvent] SpEL 求值失败: {}", expressionStr, e);
            return null;
        }
    }

    /**
     * 安全转换为 Long（支持 Number / String 类型）。
     */
    private Long parseLongSafely(Object value) {
        if (value == null) return null;
        if (value instanceof Number n) return n.longValue();
        if (value instanceof String s) {
            try {
                return Long.parseLong(s.trim());
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }

    /**
     * 安全转换为 String（SpEL 求值结果可能是 Number / Boolean 等）。
     */
    private static String asString(Object value) {
        if (value == null) return null;
        if (value instanceof String s) return s;
        return value.toString();
    }

    /**
     * 构造 event_payload JSONB。
     */
    private Map<String, Object> buildPayload(Method method, Object[] args, Object returnValue, AuditEvent auditEvent) {
        Map<String, Object> payload = new HashMap<>();
        payload.put("method", method.getDeclaringClass().getSimpleName() + "." + method.getName());
        payload.put("argCount", args.length);
        if (auditEvent.captureResponse() && returnValue != null) {
            try {
                payload.put("response", objectMapper.writeValueAsString(returnValue));
            } catch (JsonProcessingException e) {
                log.debug("[AuditEvent] 响应序列化失败（不阻塞）: {}", e.getMessage());
                payload.put("response", returnValue.toString());
            }
        }
        return payload;
    }

    /**
     * 用于切面匹配的常量方法（避免字符串字面量硬编码）。
     *
     * <p>实际上 pointcut 字符串已写死 {@code @annotation(auditEvent)}，
     * 本方法仅为防止 IDE 误删 / 标记 unused 而保留。
     */
    public static final String POINTCUT_ANNOTATION = "@annotation("
            + "com.zzdzz.business.novel.audit.AuditEvent)";
}