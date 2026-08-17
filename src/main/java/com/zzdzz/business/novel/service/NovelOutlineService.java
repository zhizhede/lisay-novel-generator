package com.zzdzz.business.novel.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zzdzz.business.novel.api.dto.NovelOutlineQueryDTO;
import com.zzdzz.business.novel.api.form.NovelOutlineCreateFormReq;
import com.zzdzz.business.novel.api.form.NovelOutlineUpdateFormReq;
import com.zzdzz.business.novel.api.vo.NovelOutlineDetailVO;
import com.zzdzz.business.novel.api.vo.NovelOutlineListVO;
import com.zzdzz.business.novel.audit.AuditEvent;
import com.zzdzz.business.novel.audit.EntityType;
import com.zzdzz.business.novel.common.NovelConstants;
import com.zzdzz.business.novel.persistence.entity.NovelOutlineDO;
import com.zzdzz.business.novel.persistence.mapper.NovelOutlineMapper;
import com.zzdzz.business.novel.persistence.mapper.NovelProjectMapper;
import com.zzdzz.business.novel.service.converter.NovelOutlineDetailConverter;
import com.zzdzz.business.novel.service.converter.NovelOutlineListConverter;
import com.zzdzz.common.api.vo.PageResp;
import com.zzdzz.common.exception.BizException;
import com.zzdzz.common.result.ResultCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 大纲 Service（业务侧 §3 ④，纯 CRUD）。
 *
 * <p>状态机（与 NovelConstants §1 对齐）：
 * <pre>
 *   0=草稿 → 1=生成中 → 2=已生成 → 3=已校对 → 4=已发布
 *                    ↓
 *                    5=生成失败（保留 result + errorMessage，可重生成）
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
 * @author novel-generator
 * @since P3 Day 3.5 (2026-08-01)
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class NovelOutlineService {

    private final NovelOutlineMapper outlineMapper;
    private final NovelProjectMapper projectMapper;
    private final NovelOutlineListConverter listConverter;       // A1 配套
    private final NovelOutlineDetailConverter detailConverter;   // A1 配套

    /** 允许的状态流转图（from -> 允许的 to 集合）。与 NovelProjectService 保持一致。 */
    private static final Map<Short, Set<Short>> ALLOWED_TRANSITIONS = Map.of(
        NovelConstants.STATUS_DRAFT,             Set.of(NovelConstants.STATUS_DRAFT, NovelConstants.STATUS_GENERATING),
        NovelConstants.STATUS_GENERATING,        Set.of(NovelConstants.STATUS_GENERATING, NovelConstants.STATUS_GENERATED, NovelConstants.STATUS_GENERATION_FAILED),
        NovelConstants.STATUS_GENERATED,         Set.of(NovelConstants.STATUS_GENERATED, NovelConstants.STATUS_PROOFREAD),
        NovelConstants.STATUS_PROOFREAD,         Set.of(NovelConstants.STATUS_PROOFREAD, NovelConstants.STATUS_PUBLISHED),
        NovelConstants.STATUS_PUBLISHED,         Set.of(NovelConstants.STATUS_PUBLISHED),
        NovelConstants.STATUS_GENERATION_FAILED, Set.of(NovelConstants.STATUS_GENERATION_FAILED, NovelConstants.STATUS_DRAFT)
    );

    // ==================== 查询 ====================

    public PageResp<NovelOutlineListVO> list(NovelOutlineQueryDTO query) {
        long current = query.getCurrent() == null || query.getCurrent() < 1 ? 1L : query.getCurrent();
        long size = query.getSize() == null || query.getSize() < 1 ? 20L : Math.min(query.getSize(), 100L);
        Page<NovelOutlineDO> page = new Page<>(current, size);
        LambdaQueryWrapper<NovelOutlineDO> w = new LambdaQueryWrapper<NovelOutlineDO>()
                .orderByDesc(NovelOutlineDO::getCreateTime);
        if (query.getProjectId() != null) {
            w.eq(NovelOutlineDO::getProjectId, query.getProjectId());
        }
        if (query.getStructureType() != null) {
            w.eq(NovelOutlineDO::getStructureType, query.getStructureType());
        }
        if (query.getStatus() != null) {
            w.eq(NovelOutlineDO::getStatus, query.getStatus());
        }
        if (query.getKeyword() != null && !query.getKeyword().isBlank()) {
            w.like(NovelOutlineDO::getTitle, query.getKeyword().trim());
        }
        Page<NovelOutlineDO> res = outlineMapper.selectPage(page, w);
        List<NovelOutlineListVO> records = listConverter.toListVO(res.getRecords());
        return PageResp.<NovelOutlineListVO>builder()
                .records(records)
                .total(res.getTotal())
                .current(res.getCurrent())
                .size(res.getSize())
                .build();
    }

    public NovelOutlineDetailVO get(Long id) {
        return detailConverter.toVO(loadOrThrow(id));
    }

    /**
     * 客户端分页列表（按 created_by 强校验，A1 配套）。
     */
    public PageResp<NovelOutlineListVO> listByCreator(Long current, Long size) {
        Long userId = com.zzdzz.common.context.UserContext.getUserId();
        if (userId == null) {
            throw new BizException(ResultCode.AI_INPUT_EMPTY, "未登录或 token 无效");
        }
        Page<NovelOutlineDO> page = new Page<>(current, size);
        LambdaQueryWrapper<NovelOutlineDO> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(NovelOutlineDO::getCreatedBy, userId);
        wrapper.orderByDesc(NovelOutlineDO::getUpdateTime);
        IPage<NovelOutlineDO> res = outlineMapper.selectPage(page, wrapper);
        List<NovelOutlineListVO> records = listConverter.toListVO(res.getRecords());
        return PageResp.<NovelOutlineListVO>builder()
            .records(records)
            .total(res.getTotal())
            .current(current)
            .size(size)
            .build();
    }

    private NovelOutlineDO loadOrThrow(Long id) {
        NovelOutlineDO entity = outlineMapper.selectById(id);
        if (entity == null) {
            throw new BizException(ResultCode.NOVEL_OUTLINE_NOT_FOUND, "id=" + id);
        }
        return entity;
    }

    // ==================== 创建 ====================

    @Transactional
    @AuditEvent(
        eventType = NovelConstants.EVENT_OUTLINE_CREATED,
        entityType = EntityType.NOVEL_OUTLINE,
        entityIdSpel = "#result",
        projectIdSpel = "#result",
        remark = "'创建大纲: ' + #form.title"
    )
    public Long create(NovelOutlineCreateFormReq form) {
        if (projectMapper.selectById(form.getProjectId()) == null) {
            throw new BizException(ResultCode.NOVEL_PROJECT_NOT_FOUND, "projectId=" + form.getProjectId());
        }
        NovelOutlineDO entity = new NovelOutlineDO();
        entity.setProjectId(form.getProjectId());
        entity.setTitle(form.getTitle());
        entity.setSummary(form.getSummary());
        entity.setStructureType(form.getStructureType() == null ? "tree" : form.getStructureType());
        entity.setTotalChapters(form.getTotalChapters() == null ? NovelConstants.DEFAULT_TOTAL_CHAPTERS : form.getTotalChapters());
        entity.setTotalVolumes(form.getTotalVolumes() == null ? NovelConstants.DEFAULT_TOTAL_VOLUMES : form.getTotalVolumes());
        entity.setVersionTag(NovelConstants.DEFAULT_VERSION_TAG);
        entity.setStatus(NovelConstants.STATUS_DRAFT);
        outlineMapper.insert(entity);
        return entity.getId();
    }

    // ==================== 更新 ====================

    @Transactional
    @AuditEvent(
        eventType = NovelConstants.EVENT_OUTLINE_UPDATED,
        entityType = EntityType.NOVEL_OUTLINE,
        entityIdSpel = "#id",
        projectIdSpel = "#id",
        remark = "'更新大纲 id=' + #id"
    )
    public void update(Long id, NovelOutlineUpdateFormReq form) {
        NovelOutlineDO entity = loadOrThrow(id);
        if (form.getStatus() != null && !form.getStatus().equals(entity.getStatus())) {
            Short from = entity.getStatus();
            Short to = form.getStatus();
            Set<Short> allowed = ALLOWED_TRANSITIONS.getOrDefault(from, Set.of());
            if (!allowed.contains(to)) {
                throw new BizException(ResultCode.NOVEL_INVALID_STATUS_TRANSITION,
                    "状态不允许从 " + from + " 跳转到 " + to + " (允许: " + allowed + ")");
            }
        }
        if (form.getTitle() != null) entity.setTitle(form.getTitle());
        if (form.getSummary() != null) entity.setSummary(form.getSummary());
        if (form.getStructureType() != null) entity.setStructureType(form.getStructureType());
        if (form.getTotalChapters() != null) entity.setTotalChapters(form.getTotalChapters());
        if (form.getTotalVolumes() != null) entity.setTotalVolumes(form.getTotalVolumes());
        if (form.getVersionTag() != null) entity.setVersionTag(form.getVersionTag());
        if (form.getStatus() != null) entity.setStatus(form.getStatus());
        int affected = outlineMapper.updateById(entity);
        if (affected == 0) {
            throw new BizException(ResultCode.INTERNAL_ERROR, "更新失败（可能版本冲突或已删除）");
        }
    }

    // ==================== 删除 ====================

    @Transactional
    @AuditEvent(
        eventType = NovelConstants.EVENT_OUTLINE_DELETED,
        entityType = EntityType.NOVEL_OUTLINE,
        entityIdSpel = "#id",
        projectIdSpel = "#id",
        remark = "'软删除大纲 id=' + #id"
    )
    public void delete(Long id) {
        loadOrThrow(id);
        int affected = outlineMapper.deleteById(id);
        if (affected == 0) {
            throw new BizException(ResultCode.INTERNAL_ERROR, "删除失败");
        }
    }

    /**
     * 客户端按 id 查详情（带 created_by 强校验，A1 深修复）。
     */
    public NovelOutlineDetailVO getByCreator(Long id) {
        NovelOutlineDO entity = outlineMapper.selectById(id);
        ensureOwnedByCreator(entity, ResultCode.NOVEL_OUTLINE_NOT_FOUND,
            ResultCode.NOVEL_OUTLINE_ACCESS_DENIED, "大纲");
        return detailConverter.toVO(entity);
    }

    /**
     * 客户端更新大纲（带 created_by 强校验，A1 深修复）。
     */
    @Transactional
    public void updateByCreator(Long id, NovelOutlineUpdateFormReq form) {
        NovelOutlineDO entity = outlineMapper.selectById(id);
        ensureOwnedByCreator(entity, ResultCode.NOVEL_OUTLINE_NOT_FOUND,
            ResultCode.NOVEL_OUTLINE_ACCESS_DENIED, "大纲");
        BeanUtils.copyProperties(form, entity, "id");
        outlineMapper.updateById(entity);
    }

    /**
     * 客户端删除大纲（带 created_by 强校验，A1 深修复）。
     */
    @Transactional
    public void deleteByCreator(Long id) {
        NovelOutlineDO entity = outlineMapper.selectById(id);
        ensureOwnedByCreator(entity, ResultCode.NOVEL_OUTLINE_NOT_FOUND,
            ResultCode.NOVEL_OUTLINE_ACCESS_DENIED, "大纲");
        int affected = outlineMapper.deleteById(id);
        if (affected == 0) {
            throw new BizException(ResultCode.INTERNAL_ERROR, "删除失败");
        }
    }

    /**
     * 校验实体存在 + 软删除状态 + created_by == currentUserId。
     */
    private void ensureOwnedByCreator(NovelOutlineDO entity, ResultCode notFound,
                                       ResultCode accessDenied, String entityName) {
        if (entity == null || entity.getDeleted() != null && entity.getDeleted() != 0) {
            throw new BizException(notFound, entityName + "不存在或已删除");
        }
        Long userId = com.zzdzz.common.context.UserContext.getUserId();
        // createdBy 是 Long(userId)，必须 Long.equals(Long)；String.equals(Long) 恒 false 会误杀本人
        if (userId == null || !userId.equals(entity.getCreatedBy())) {
            throw new BizException(accessDenied, "无权操作他人的" + entityName);
        }
    }

}