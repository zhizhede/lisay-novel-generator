package com.zzdzz.business.novel.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zzdzz.business.novel.api.dto.NovelProjectQueryDTO;
import com.zzdzz.business.novel.api.form.NovelProjectCreateFormReq;
import com.zzdzz.business.novel.api.form.NovelProjectUpdateFormReq;
import com.zzdzz.business.novel.api.vo.NovelProjectDetailVO;
import com.zzdzz.business.novel.api.vo.NovelProjectListVO;
import com.zzdzz.business.novel.audit.AuditEvent;
import com.zzdzz.business.novel.audit.EntityType;
import com.zzdzz.business.novel.common.NovelConstants;
import com.zzdzz.business.novel.persistence.entity.NovelProjectDO;
import com.zzdzz.business.novel.persistence.mapper.NovelProjectMapper;
import com.zzdzz.common.api.vo.PageResp;
import com.zzdzz.common.exception.BizException;
import com.zzdzz.common.result.ResultCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 小说项目 Service（业务侧 §3 ①，纯 CRUD，不调 AI）。
 *
 * <p>状态机（详见 {@link NovelConstants}）：
 * <pre>
 *   0=草稿       1=生成中       2=已生成
 *   3=已校对     4=已发布       5=生成失败
 * </pre>
 *
 * <p>状态流转约束（非法流转抛 {@code NOVEL_INVALID_STATUS_TRANSITION = 6201}）：
 * <ul>
 *   <li>草稿(0) → 生成中(1) / 草稿(0)</li>
 *   <li>生成中(1) → 已生成(2) / 生成失败(5) / 生成中(1)</li>
 *   <li>已生成(2) → 已校对(3) / 已生成(2)</li>
 *   <li>已校对(3) → 已发布(4) / 已校对(3)</li>
 *   <li>已发布(4) → 已发布(4)（终态）</li>
 *   <li>生成失败(5) → 草稿(0) / 生成失败(5)（重试）</li>
 * </ul>
 *
 * <p>按 §3.2.4 红线，Service 出参只允许 VO/DetailDTO/QueryDTO，不暴露 DO。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class NovelProjectService {

    private final NovelProjectMapper projectMapper;

    /** 允许的状态流转图（from -> 允许的 to 集合）。 */
    private static final Map<Short, Set<Short>> ALLOWED_TRANSITIONS = Map.of(
        NovelConstants.STATUS_DRAFT,           Set.of(NovelConstants.STATUS_DRAFT, NovelConstants.STATUS_GENERATING),
        NovelConstants.STATUS_GENERATING,      Set.of(NovelConstants.STATUS_GENERATING, NovelConstants.STATUS_GENERATED, NovelConstants.STATUS_GENERATION_FAILED),
        NovelConstants.STATUS_GENERATED,       Set.of(NovelConstants.STATUS_GENERATED, NovelConstants.STATUS_PROOFREAD),
        NovelConstants.STATUS_PROOFREAD,       Set.of(NovelConstants.STATUS_PROOFREAD, NovelConstants.STATUS_PUBLISHED),
        NovelConstants.STATUS_PUBLISHED,       Set.of(NovelConstants.STATUS_PUBLISHED),
        NovelConstants.STATUS_GENERATION_FAILED, Set.of(NovelConstants.STATUS_GENERATION_FAILED, NovelConstants.STATUS_DRAFT)
    );

    // ==================== 查询 ====================

    public PageResp<NovelProjectListVO> list(NovelProjectQueryDTO query) {
        long current = query.getCurrent() == null || query.getCurrent() < 1 ? 1L : query.getCurrent();
        long size = query.getSize() == null || query.getSize() < 1 ? 20L : Math.min(query.getSize(), 100L);
        Page<NovelProjectDO> page = new Page<>(current, size);
        LambdaQueryWrapper<NovelProjectDO> w = new LambdaQueryWrapper<NovelProjectDO>()
                // 注意：不需要再 .eq(Deleted, 0)，yml 配置 logic-delete-field: deleted 后，
                // MyBatis-Plus 自动追加 WHERE deleted=0（Page 也会自动过滤）
                .orderByDesc(NovelProjectDO::getCreateTime);
        if (query.getKeyword() != null && !query.getKeyword().isBlank()) {
            String kw = query.getKeyword().trim();
            w.and(q -> q.like(NovelProjectDO::getCode, kw).or().like(NovelProjectDO::getTitle, kw));
        }
        if (query.getStatus() != null) {
            w.eq(NovelProjectDO::getStatus, query.getStatus());
        }
        Page<NovelProjectDO> res = projectMapper.selectPage(page, w);
        List<NovelProjectListVO> records = res.getRecords().stream().map(this::toListVO).toList();
        return PageResp.<NovelProjectListVO>builder()
                .records(records)
                .total(res.getTotal())
                .current(res.getCurrent())
                .size(res.getSize())
                .build();
    }

    public NovelProjectDetailVO get(Long id) {
        return toDetailVO(loadOrThrow(id));
    }

    /**
     * 按 id 加载实体，软删除自动由 MP 过滤（{@code logic-delete-field=deleted}）。
     * <p>不存在或已删除抛 {@link ResultCode#NOVEL_PROJECT_NOT_FOUND} = 6001。
     */
    private NovelProjectDO loadOrThrow(Long id) {
        NovelProjectDO entity = projectMapper.selectById(id);
        if (entity == null) {
            throw new BizException(ResultCode.NOVEL_PROJECT_NOT_FOUND, "id=" + id);
        }
        return entity;
    }

    // ==================== 创建 ====================

    /**
     * 创建小说项目。
     *
     * <p>code 唯一性由 DB 层 partial unique index 保证（{@code WHERE deleted=0}）。
     * 重复 code 会抛 SQL 异常，捕获后转 {@link ResultCode#DATA_ALREADY_EXISTS} = 2002。
     */
    @Transactional
    @AuditEvent(
        eventType = NovelConstants.EVENT_PROJECT_CREATED,
        entityType = EntityType.NOVEL_PROJECT,
        entityIdSpel = "#result",
        projectIdSpel = "#result",
        remark = "'创建小说项目: ' + #form.title"
    )
    public Long create(NovelProjectCreateFormReq form) {
        NovelProjectDO entity = new NovelProjectDO();
        entity.setCode(form.getCode());
        entity.setTitle(form.getTitle());
        entity.setGenre(form.getGenre());
        entity.setStyleGuideId(form.getStyleGuideId());
        entity.setTargetChapterCount(form.getTargetChapterCount());
        entity.setTargetWordCount(form.getTargetWordCount());
        entity.setDescription(form.getDescription());
        entity.setStatus(NovelConstants.STATUS_DRAFT);
        // 审计字段（createdBy/updatedBy/createTime/updateTime/version/deleted）
        // 由 AuditMetaObjectHandler 自动填充
        try {
            projectMapper.insert(entity);
        } catch (DuplicateKeyException e) {
            // code 重复（partial unique index WHERE deleted=0）
            throw new BizException(ResultCode.DATA_ALREADY_EXISTS, "code 已存在: " + form.getCode());
        }
        return entity.getId();
    }

    // ==================== 更新 ====================

    /**
     * 更新小说项目。
     *
     * <p>code 是业务主键，禁止修改（修改 code = 违反数据完整性）。
     * <p>乐观锁自动生效（{@code @Version} + OptimisticLockerInnerInterceptor 已注册）。
     */
    @Transactional
    @AuditEvent(
        eventType = NovelConstants.EVENT_PROJECT_UPDATED,
        entityType = EntityType.NOVEL_PROJECT,
        entityIdSpel = "#id",
        projectIdSpel = "#id",
        remark = "'更新小说项目 id=' + #id"
    )
    public void update(Long id, NovelProjectUpdateFormReq form) {
        NovelProjectDO entity = loadOrThrow(id);
        if (form.getTitle() != null) entity.setTitle(form.getTitle());
        if (form.getGenre() != null) entity.setGenre(form.getGenre());
        if (form.getStyleGuideId() != null) entity.setStyleGuideId(form.getStyleGuideId());
        if (form.getTargetChapterCount() != null) entity.setTargetChapterCount(form.getTargetChapterCount());
        if (form.getTargetWordCount() != null) entity.setTargetWordCount(form.getTargetWordCount());
        if (form.getDescription() != null) entity.setDescription(form.getDescription());
        if (form.getStatus() != null && !form.getStatus().equals(entity.getStatus())) {
            validateStatusTransition(entity.getStatus(), form.getStatus());
            entity.setStatus(form.getStatus());
        }
        int affected = projectMapper.updateById(entity);
        if (affected == 0) {
            throw new BizException(ResultCode.INTERNAL_ERROR, "更新失败（可能版本冲突或已删除）");
        }
    }

    private void validateStatusTransition(Short from, Short to) {
        Set<Short> allowed = ALLOWED_TRANSITIONS.getOrDefault(from, Set.of());
        if (!allowed.contains(to)) {
            throw new BizException(ResultCode.NOVEL_INVALID_STATUS_TRANSITION,
                "不允许从状态 " + from + " 流转到 " + to);
        }
    }

    // ==================== 删除 ====================

    /**
     * 软删除小说项目（{@code deleted=1}）。
     *
     * <p>已发布项目不可删除（抛 {@code NOVEL_CHAPTER_PUBLISHED_LOCKED = 6302}）。
     */
    @Transactional
    @AuditEvent(
        eventType = NovelConstants.EVENT_PROJECT_DELETED,
        entityType = EntityType.NOVEL_PROJECT,
        entityIdSpel = "#id",
        projectIdSpel = "#id",
        remark = "'软删除小说项目 id=' + #id"
    )
    public void delete(Long id) {
        NovelProjectDO entity = loadOrThrow(id);
        if (entity.getStatus() == NovelConstants.STATUS_PUBLISHED) {
            throw new BizException(ResultCode.NOVEL_CHAPTER_PUBLISHED_LOCKED, "已发布项目不可删除");
        }
        // MP 配置 logic-delete-field=deleted + logic-delete-value=1
        // deleteById 自动转成 UPDATE novel_project SET deleted=1 WHERE id=? AND version=?
        int affected = projectMapper.deleteById(id);
        if (affected == 0) {
            throw new BizException(ResultCode.INTERNAL_ERROR, "删除失败");
        }
    }

    // ==================== DO → VO 投影（Service 层做，禁止 Mapper 直接返回 VO） ====================

    private NovelProjectListVO toListVO(NovelProjectDO e) {
        return NovelProjectListVO.builder()
                .id(e.getId())
                .code(e.getCode())
                .title(e.getTitle())
                .genre(e.getGenre())
                .styleGuideId(e.getStyleGuideId())
                .targetChapterCount(e.getTargetChapterCount())
                .targetWordCount(e.getTargetWordCount())
                .status(e.getStatus())
                .createTime(e.getCreateTime())
                .updateTime(e.getUpdateTime())
                .build();
    }

    private NovelProjectDetailVO toDetailVO(NovelProjectDO e) {
        return NovelProjectDetailVO.builder()
                .id(e.getId())
                .code(e.getCode())
                .title(e.getTitle())
                .genre(e.getGenre())
                .styleGuideId(e.getStyleGuideId())
                .targetChapterCount(e.getTargetChapterCount())
                .targetWordCount(e.getTargetWordCount())
                .description(e.getDescription())
                .status(e.getStatus())
                .createdBy(e.getCreatedBy())
                .updatedBy(e.getUpdatedBy())
                .createTime(e.getCreateTime())
                .updateTime(e.getUpdateTime())
                .build();
    }
}