package com.zzdzz.business.novel.audit;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 业务事件审计注解（与 ai_audit_log 互补，P3-now 2026-07-26 新增）。
 *
 * <p>用于业务 Service 方法，自动写入 {@code novel_event_log} 表：
 * <ul>
 *   <li>何时：方法正常返回后（{@code @AfterReturning}）</li>
 *   <li>记录内容：事件类型 / 实体类型 / 实体 ID / 操作人 / 项目 ID / 备注</li>
 *   <li>失败处理：日志写入失败不抛异常（异步审计不应阻塞业务）</li>
 * </ul>
 *
 * <p><b>使用示例</b>：
 * <pre>{@code
 * @Service
 * @RequiredArgsConstructor
 * public class NovelChapterService {
 *
 *     @AuditEvent(
 *         eventType = NovelConstants.EVENT_CHAPTER_GENERATED,
 *         entityType = "novel_chapter",
 *         entityIdSpel = "#chapter.id",
 *         projectIdSpel = "#chapter.projectId",
 *         remark = "AI 自动生成章节"
 *     )
 *     public ChapterGenResp generateChapter(ChapterGenReq req) { ... }
 * }
 * }</pre>
 *
 * <p><b>与 ai_audit_log 的关系</b>：
 * <ul>
 *   <li>{@code ai_audit_log}：AI 调用层（输入/输出/tokens/错误码），由 SkillEngine AOP 自动写</li>
 *   <li>{@code novel_event_log}：业务事件流（项目创建/大纲生成/章节发布），由 {@code @AuditEvent} 触发</li>
 *   <li>两个表职责互补，不重叠</li>
 * </ul>
 *
 * @see AuditEventAspect
 * @see com.zzdzz.business.novel.service.NovelEventLogService
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface AuditEvent {

    /**
     * 事件类型（必填）。
     *
     * <p>约定（{@link com.zzdzz.business.novel.common.NovelConstants}）：
     * <ul>
     *   <li>{@code PROJECT_CREATED} / {@code PROJECT_UPDATED}</li>
     *   <li>{@code WORLDVIEW_GENERATED} / {@code CHARACTER_CREATED}</li>
     *   <li>{@code OUTLINE_GENERATED} / {@code CHAPTER_OUTLINE_GENERATED}</li>
     *   <li>{@code CHAPTER_GENERATED} / {@code CHAPTER_VERSION_CREATED}</li>
     *   <li>{@code CHAPTER_VERSION_ROLLED_BACK} / {@code CHAPTER_PUBLISHED}</li>
     * </ul>
     */
    String eventType();

    /**
     * 实体类型（必填，强类型 enum）。
     *
     * <p>必须是 {@link EntityType} 枚举值之一，<b>编译期保证</b>不可能写错字。
     * 例如 {@code EntityType.NOVEL_PROJECT} 对应表 {@code novel_project}。
     *
     * <p>Day 2 设计层面修复：之前用 {@code String "novel_project"}，可任意拼错；
     * 改为 enum 后，{@code @AuditEvent(entityType = "novel_prjoect")} 会编译失败。
     */
    EntityType entityType();

    /**
     * 实体 ID 的 SpEL 表达式（可选）。
     *
     * <p>从方法参数中提取实体 ID，如：
     * <ul>
     *   <li>{@code "#req.chapterId"}（从参数对象的属性提取）</li>
     *   <li>{@code "#chapter.id"}（命名参数）</li>
     *   <li>{@code "#p0"}（按位置）</li>
     *   <li>留空 → 实体 ID 留空（适用于批量操作）</li>
     * </ul>
     */
    String entityIdSpel() default "";

    /**
     * 项目 ID 的 SpEL 表达式（可选）。
     *
     * <p>必填场景：所有 {@code novel_*} 表都需要按 {@code project_id} 做权限隔离和审计。
     * 留空 → 项目 ID 留空（仅当事件不绑定具体项目时，如 {@code PROJECT_CREATED} 事件本身）。
     */
    String projectIdSpel() default "";

    /**
     * 备注（可选）。
     *
     * <p>支持 SpEL 表达式，从参数中提取动态信息，如：
     * <ul>
     *   <li>{@code "'重生成原因：' + #req.userFeedback"}</li>
     *   <li>{@code "'章节号：' + #req.chapterNo"}</li>
     * </ul>
     */
    String remark() default "";

    /**
     * 是否记录响应内容到 {@code event_payload}（默认 false）。
     *
     * <p>开启后会序列化方法返回值到 JSONB 字段，便于业务回溯。
     * 建议仅在响应内容小且敏感度低时开启（如状态切换的 DTO）。
     */
    boolean captureResponse() default false;
}