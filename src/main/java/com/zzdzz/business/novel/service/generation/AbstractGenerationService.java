package com.zzdzz.business.novel.service.generation;

import com.zzdzz.ai.skill.engine.SkillEngine;
import com.zzdzz.ai.skill.model.SkillRequest;
import com.zzdzz.ai.skill.model.SkillResponse;
import com.zzdzz.business.novel.common.NovelConstants;
import com.zzdzz.common.context.UserContext;
import com.zzdzz.common.exception.BizException;
import com.zzdzz.common.persistence.entity.BaseAuditEntity;
import com.zzdzz.common.result.ResultCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 小说业务"AI 生成"基类（V1.③ 生成失败回滚通用模式）。
 *
 * <p>解决 6 个业务 Service（项目/世界观/角色/大纲/细纲/正文）都需要写的
 * try-catch 重复模式：把"生成中→成功/失败"状态机 + errorMessage 写入 +
 * 乐观锁异常捕获逻辑统一收口在这里。
 *
 * <p><b>设计原则</b>：
 * <ul>
 *   <li>模板方法模式：{@link #generate(Object)} 是不变骨架，5 个抽象方法由子类实现</li>
 *   <li>事务下放：基类<b>不加</b> {@code @Transactional}，由具体 Service 加（避免基类统一事务
 *       导致锁粒度过粗）—— 子类 Service 可在 {@code @Transactional} 内部调 {@code generate()}</li>
 *   <li>状态字段：基类不强制字段名，只调用 {@link #setGeneratingStatus} /
 *       {@link #setGeneratedStatus} / {@link #setFailedStatus} 三个抽象钩子，
 *       由子类决定字段位置（{@code status} 或 {@code status}/{@code error_message}）</li>
 *   <li>异常翻译：AI 链路异常（{@link SkillExecutionException} 等）透传给 GlobalExceptionHandler；
 *       非 AI 异常统一包成 {@link BizException(ResultCode#NOVEL_*_GENERATION_FAILED)}</li>
 *   <li>乐观锁：依赖 {@link BaseAuditEntity#version}，MP updateById 自动追加 WHERE version = ?</li>
 * </ul>
 *
 * <p><b>典型用法</b>：
 * <pre>{@code
 * @Service
 * @RequiredArgsConstructor
 * public class NovelChapterServiceImpl extends AbstractGenerationService<NovelChapterDO, ChapterGenReq, ChapterGenResp> {
 *
 *     @Override
 *     protected String getSkillCode() { return NovelConstants.SKILL_CHAPTER_GEN; }
 *
 *     @Override
 *     protected NovelChapterDO getEntityForUpdate(ChapterGenReq req) {
 *         return chapterMapper.selectById(req.getChapterId());
 *     }
 *
 *     @Override
 *     protected SkillRequest buildSkillRequest(ChapterGenReq req, NovelChapterDO entity) {
 *         return SkillRequest.builder()
 *             .skillCode(getSkillCode())
 *             .userInput(req.getUserInput())
 *             .var("chapterNo", entity.getChapterNo())
 *             .var("title", entity.getTitle())
 *             .var("povCharacterId", req.getPovCharacterId())
 *             .build();
 *     }
 *
 *     @Override
 *     protected void handleSuccess(NovelChapterDO entity, SkillResponse resp) {
 *         entity.setContent(resp.getContent());
 *         entity.setWordCount(countWords(resp.getContent()));
 *     }
 *
 *     @Override
 *     protected ChapterGenResp buildResponse(NovelChapterDO entity, SkillResponse resp) {
 *         return ChapterGenResp.builder()
 *             .chapterId(entity.getId())
 *             .content(entity.getContent())
 *             .wordCount(entity.getWordCount())
 *             .build();
 *     }
 *
 *     @Override
 *     protected void setGeneratingStatus(NovelChapterDO entity) {
 *         entity.setStatus(NovelConstants.STATUS_GENERATING);
 *     }
 *
 *     @Override
 *     protected void setGeneratedStatus(NovelChapterDO entity) {
 *         entity.setStatus(NovelConstants.STATUS_GENERATED);
 *     }
 *
 *     @Override
 *     protected void setFailedStatus(NovelChapterDO entity, String errorMessage) {
 *         entity.setStatus(NovelConstants.STATUS_GENERATION_FAILED);
 *         entity.setErrorMessage(errorMessage);
 *     }
 *
 *     // 业务方法，对外暴露
 *     @Transactional
 *     public ChapterGenResp generateChapter(ChapterGenReq req) {
 *         return generate(req);
 *     }
 * }
 * }</pre>
 *
 * <p><b>DEEP</b>：为什么不在基类上加 {@code @Transactional}？
 * <ol>
 *   <li>事务粒度——基类一个事务包所有状态写，锁竞争大；子类按业务切事务粒度更细</li>
 *   <li>嵌套风险——如果业务方用 {@code TransactionTemplate} 编程式事务，基类的 {@code @Transactional}
 *       会变成 REQUIRED 嵌套，可能违反预期</li>
 *   <li>可测性——单测基类时不需要事务管理器；具体 Service 测业务方法时单独验证事务边界</li>
 * </ol>
 *
 * @param <E>   业务实体类型（继承 {@link BaseAuditEntity}，含 {@code version} 乐观锁字段）
 * @param <REQ> 业务请求 DTO
 * @param <RES> 业务响应 DTO
 *
 * @see NovelConstants#STATUS_GENERATING
 * @see NovelConstants#STATUS_GENERATED
 * @see NovelConstants#STATUS_GENERATION_FAILED
 * @see com.zzdzz.common.persistence.handler.AuditMetaObjectHandler
 */
@Slf4j
@Getter
@RequiredArgsConstructor
public abstract class AbstractGenerationService<E extends BaseAuditEntity, REQ, RES> {

    /** AI Skill 引擎（P1 已搭好，9 状态机含 INTERNAL 调用） */
    protected final SkillEngine skillEngine;

    /** 编程式事务（子类可选用，决定 status 更新是否在事务内） */
    protected final TransactionTemplate transactionTemplate;

    /**
     * 模板方法：业务生成主入口。
     *
     * <p>状态机流程：
     * <pre>
     *   setGeneratingStatus() ─→ updateEntity()      // status=1 生成中
     *          │
     *          ▼
     *   skillEngine.invoke(skillRequest)              // 调 AI
     *          │
     *   ┌──────┴──────┐
     *   ▼             ▼
     * 成功            失败
     *   │             │
     *   ▼             ▼
     * handleSuccess() setFailedStatus(errorMessage)
     * setGeneratedStatus() updateEntity()        // status=2 已生成 / status=5 生成失败
     * updateEntity()
     *   │
     *   ▼
     * buildResponse()
     * </pre>
     *
     * <p>异常分类：
     * <ul>
     *   <li>{@link BizException}（含 AI 错误码 4xxx）→ 透传，前端直接收到 AI 错误码</li>
     *   <li>其他异常 → 包装为 {@link BizException(ResultCode#NOVEL_*_GENERATION_FAILED)}</li>
     *   <li>{@code OptimisticLockerException}（乐观锁冲突）→ 同上包装</li>
     * </ul>
     *
     * @param req 业务请求
     * @return 业务响应
     * @throws BizException 业务异常（含 AI 错误码 / 业务错误码）
     */
    public RES generate(REQ req) {
        // 1. 加载实体（事务外做查询，避免长事务）
        E entity = getEntityForUpdate(req);
        if (entity == null) {
            throw new BizException(deriveNotFoundCode(), "实体不存在，无法生成");
        }

        // 2. 设置"生成中"状态
        setGeneratingStatus(entity);
        updateEntity(entity);

        // 3. 调 AI Skill
        SkillResponse skillResp;
        try {
            SkillRequest skillReq = buildSkillRequest(req, entity);
            log.info("[生成开始] skill={} entityId={} operator={}",
                    getSkillCode(), entity.getId(), currentUserIdOrNull());
            skillResp = skillEngine.invoke(skillReq);
        } catch (BizException e) {
            // AI 错误码透传（4101/4111/4200/4340 等），让前端直接收到
            recordFailure(entity, "AI 调用失败: " + e.getMessage());
            throw e;
        } catch (Exception e) {
            // 非预期异常：包装成业务生成失败（61xx 段位）
            log.error("[生成异常] skill={} entityId={}", getSkillCode(), entity.getId(), e);
            recordFailure(entity, e.getMessage());
            throw new BizException(deriveGenerationFailedCode(),
                    "AI 生成失败: " + e.getMessage(), e);
        }

        // 4. 成功处理
        try {
            handleSuccess(entity, skillResp);
            setGeneratedStatus(entity);
            // P0 关键修复 (2026-08-14): updateEntity 抛 OptimisticLockerException
            // 时不要走 recordFailure 二次写入（会导致 status=2 + errorMessage=失败 这种不一致状态）。
            // updateEntity 自己 try/catch 区分异常类型。
            updateEntity(entity);
            log.info("[生成成功] skill={} entityId={} outputChars={}",
                    getSkillCode(), entity.getId(),
                    skillResp.getContent() == null ? 0 : skillResp.getContent().length());
            return buildResponse(entity, skillResp);
        } catch (com.baomidou.mybatisplus.core.exceptions.MybatisPlusException optimisticEx) {
            // 乐观锁冲突：status 已写成功但 version 不匹配。
            // 不能走 recordFailure 二次 setFailedStatus（会再失败留下脏数据），
            // 直接抛出原异常 + 详细日志，让上层重试或人工介入。
            log.error("[乐观锁冲突] skill={} entityId={} 当前 entity.version={}",
                    getSkillCode(), entity.getId(), entity.getVersion(), optimisticEx);
            throw new BizException(ResultCode.INTERNAL_ERROR,
                    "AI 生成成功但写入冲突（乐观锁冲突），请重试: " + optimisticEx.getMessage(),
                    optimisticEx);
        } catch (Exception e) {
            // handleSuccess 出错（如 JSON 解析、字段超长）
            log.error("[后处理异常] skill={} entityId={}", getSkillCode(), entity.getId(), e);
            recordFailure(entity, e.getMessage());
            throw new BizException(deriveGenerationFailedCode(),
                    "AI 输出后处理失败: " + e.getMessage(), e);
        }
    }

    // ============================================================
    // 抽象方法：5 个，由子类实现
    // ============================================================

    /** 返回要调用的 Skill code（如 {@code "novel.chapter-gen.v1"}） */
    protected abstract String getSkillCode();

    /** 加载要更新的实体（子类决定查询方式） */
    protected abstract E getEntityForUpdate(REQ req);

    /** 构造 Skill 请求（含 userInput + vars） */
    protected abstract SkillRequest buildSkillRequest(REQ req, E entity);

    /** 把 Skill 输出写入实体（如 content / word_count / outline_summary） */
    protected abstract void handleSuccess(E entity, SkillResponse skillResp);

    /** 构造业务响应 */
    protected abstract RES buildResponse(E entity, SkillResponse skillResp);

    // ============================================================
    // 状态钩子：3 个，由子类决定字段位置（status / error_message）
    // ============================================================

    /** 设置"生成中"状态（status=1） */
    protected abstract void setGeneratingStatus(E entity);

    /** 设置"已生成"状态（status=2） */
    protected abstract void setGeneratedStatus(E entity);

    /** 设置"生成失败"状态（status=5 + error_message） */
    protected abstract void setFailedStatus(E entity, String errorMessage);

    // ============================================================
    // 错误码映射：2 个，由子类决定 60xx / 61xx 段位
    // ============================================================

    /** 实体不存在的错误码（60xx 段位） */
    protected abstract ResultCode deriveNotFoundCode();

    /** 生成失败的错误码（61xx 段位） */
    protected abstract ResultCode deriveGenerationFailedCode();

    // ============================================================
    // 通用辅助方法（protected，子类可重写）
    // ============================================================

    /**
     * 更新实体（乐观锁自动）。子类如有特殊需求可重写。
     *
     * <p>说明：本方法<b>不在事务内</b>，调用方需自行保证事务边界。
     * 推荐在 {@code @Transactional} 方法内调用 {@link #generate(Object)}，由
     * 外层事务统一管理所有状态写。
     */
    protected abstract void updateEntity(E entity);

    /** 记录失败状态（status=5 + errorMessage + updateEntity） */
    protected final void recordFailure(E entity, String errorMessage) {
        try {
            setFailedStatus(entity, truncate(errorMessage, 2000));
            updateEntity(entity);
        } catch (Exception updateEx) {
            // 状态更新失败不应吞掉原始异常，但日志记录以便排查
            log.error("[状态回滚失败] entityId={}", entity.getId(), updateEx);
        }
    }

    /** 当前登录用户 ID（无登录态返回 null） */
    protected Long currentUserIdOrNull() {
        return UserContext.getUserId();
    }

    /** 截断异常信息（避免超长 error_message） */
    protected static String truncate(String s, int maxLen) {
        if (s == null) return null;
        return s.length() <= maxLen ? s : s.substring(0, maxLen) + "...";
    }
}