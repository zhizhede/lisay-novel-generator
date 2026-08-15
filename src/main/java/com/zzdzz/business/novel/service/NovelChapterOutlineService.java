package com.zzdzz.business.novel.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zzdzz.business.novel.api.dto.NovelChapterOutlineQueryDTO;
import com.zzdzz.business.novel.api.form.NovelChapterOutlineCreateFormReq;
import com.zzdzz.business.novel.api.form.NovelChapterOutlineUpdateFormReq;
import com.zzdzz.business.novel.api.vo.NovelChapterOutlineDetailVO;
import com.zzdzz.business.novel.api.vo.NovelChapterOutlineListVO;
import com.zzdzz.business.novel.audit.AuditEvent;
import com.zzdzz.business.novel.audit.EntityType;
import com.zzdzz.business.novel.common.NovelConstants;
import com.zzdzz.business.novel.persistence.entity.NovelChapterOutlineDO;
import com.zzdzz.business.novel.persistence.mapper.NovelChapterOutlineMapper;
import com.zzdzz.business.novel.persistence.mapper.NovelOutlineMapper;
import com.zzdzz.business.novel.persistence.mapper.NovelProjectMapper;
import com.zzdzz.common.api.vo.PageResp;
import com.zzdzz.common.exception.BizException;
import com.zzdzz.common.result.ResultCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 细纲 Service（业务侧 §3 ⑤，纯 CRUD）。
 *
 * <p>P2 Day 1 新增（2026-08-13）：之前只有流式生成入口，缺少手工 CRUD。
 * 一键 AI 生成向导曾经用大纲 ID 顶替细纲 ID 占位，导致 RAG 上下文静默丢失。
 *
 * <p>状态机约束（与 NovelOutlineService 一致）：
 * <pre>
 *   0=草稿 → 1=生成中 → 2=已生成 → 3=已校对 → 4=已发布
 *                    ↓
 *                    5=生成失败
 * </pre>
 *
 * @author novel-generator
 * @since P2 Day 1 (2026-08-13)
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class NovelChapterOutlineService {

    private final NovelChapterOutlineMapper outlineMapper;
    private final NovelOutlineMapper novelOutlineMapper;
    private final NovelProjectMapper projectMapper;

    /** 允许的状态流转图。 */
    private static final Map<Short, Set<Short>> ALLOWED_TRANSITIONS = Map.of(
        NovelConstants.STATUS_DRAFT,             Set.of(NovelConstants.STATUS_DRAFT, NovelConstants.STATUS_GENERATING),
        NovelConstants.STATUS_GENERATING,        Set.of(NovelConstants.STATUS_GENERATING, NovelConstants.STATUS_GENERATED, NovelConstants.STATUS_GENERATION_FAILED),
        NovelConstants.STATUS_GENERATED,         Set.of(NovelConstants.STATUS_GENERATED, NovelConstants.STATUS_PROOFREAD),
        NovelConstants.STATUS_PROOFREAD,         Set.of(NovelConstants.STATUS_PROOFREAD, NovelConstants.STATUS_PUBLISHED),
        NovelConstants.STATUS_PUBLISHED,         Set.of(NovelConstants.STATUS_PUBLISHED),
        NovelConstants.STATUS_GENERATION_FAILED, Set.of(NovelConstants.STATUS_GENERATION_FAILED, NovelConstants.STATUS_DRAFT)
    );

    // ==================== 查询 ====================

    public PageResp<NovelChapterOutlineListVO> list(NovelChapterOutlineQueryDTO query) {
        long current = query.getCurrent() == null || query.getCurrent() < 1 ? 1L : query.getCurrent();
        long size = query.getSize() == null || query.getSize() < 1 ? 20L : Math.min(query.getSize(), 100L);
        Page<NovelChapterOutlineDO> page = new Page<>(current, size);
        LambdaQueryWrapper<NovelChapterOutlineDO> w = new LambdaQueryWrapper<NovelChapterOutlineDO>()
                .orderByAsc(NovelChapterOutlineDO::getProjectId)
                .orderByAsc(NovelChapterOutlineDO::getChapterNo);
        if (query.getProjectId() != null) {
            w.eq(NovelChapterOutlineDO::getProjectId, query.getProjectId());
        }
        if (query.getOutlineId() != null) {
            w.eq(NovelChapterOutlineDO::getOutlineId, query.getOutlineId());
        }
        if (query.getVolumeId() != null) {
            w.eq(NovelChapterOutlineDO::getVolumeId, query.getVolumeId());
        }
        if (query.getStatus() != null) {
            w.eq(NovelChapterOutlineDO::getStatus, query.getStatus());
        }
        if (query.getKeyword() != null && !query.getKeyword().isBlank()) {
            w.like(NovelChapterOutlineDO::getTitle, query.getKeyword().trim());
        }
        Page<NovelChapterOutlineDO> res = outlineMapper.selectPage(page, w);
        List<NovelChapterOutlineListVO> records = res.getRecords().stream().map(this::toListVO).toList();
        return PageResp.<NovelChapterOutlineListVO>builder()
                .records(records)
                .total(res.getTotal())
                .current(res.getCurrent())
                .size(res.getSize())
                .build();
    }

    public NovelChapterOutlineDetailVO get(Long id) {
        return toDetailVO(loadOrThrow(id));
    }

    private NovelChapterOutlineDO loadOrThrow(Long id) {
        NovelChapterOutlineDO entity = outlineMapper.selectById(id);
        if (entity == null) {
            throw new BizException(ResultCode.NOVEL_CHAPTER_OUTLINE_NOT_FOUND, "id=" + id);
        }
        return entity;
    }

    // ==================== 创建 ====================

    @Transactional
    @AuditEvent(
        eventType = NovelConstants.EVENT_CHAPTER_OUTLINE_CREATED,
        entityType = EntityType.NOVEL_CHAPTER_OUTLINE,
        entityIdSpel = "#result",
        projectIdSpel = "#form.projectId",
        remark = "'创建细纲: ' + #form.title"
    )
    public Long create(NovelChapterOutlineCreateFormReq form) {
        if (projectMapper.selectById(form.getProjectId()) == null) {
            throw new BizException(ResultCode.NOVEL_PROJECT_NOT_FOUND, "projectId=" + form.getProjectId());
        }
        if (novelOutlineMapper.selectById(form.getOutlineId()) == null) {
            throw new BizException(ResultCode.NOVEL_OUTLINE_NOT_FOUND, "outlineId=" + form.getOutlineId());
        }
        NovelChapterOutlineDO entity = new NovelChapterOutlineDO();
        entity.setProjectId(form.getProjectId());
        entity.setOutlineId(form.getOutlineId());
        entity.setVolumeId(form.getVolumeId());
        entity.setChapterNo(form.getChapterNo());
        entity.setTitle(form.getTitle());
        entity.setSummary(form.getSummary());
        entity.setConflict(form.getConflict());
        entity.setEmotionArc(form.getEmotionArc());
        entity.setKeyScenes(form.getKeyScenes());
        entity.setCharactersMentioned(form.getCharactersMentioned());
        entity.setPovCharacterId(form.getPovCharacterId());
        entity.setWordCountTarget(form.getWordCountTarget());
        entity.setVersionTag(form.getVersionTag() == null ? NovelConstants.DEFAULT_VERSION_TAG : form.getVersionTag());
        entity.setStatus(NovelConstants.STATUS_DRAFT);
        outlineMapper.insert(entity);
        return entity.getId();
    }

    // ==================== 更新 ====================

    @Transactional
    @AuditEvent(
        eventType = NovelConstants.EVENT_CHAPTER_OUTLINE_UPDATED,
        entityType = EntityType.NOVEL_CHAPTER_OUTLINE,
        entityIdSpel = "#id",
        projectIdSpel = "#id",
        remark = "'更新细纲 id=' + #id"
    )
    public void update(Long id, NovelChapterOutlineUpdateFormReq form) {
        NovelChapterOutlineDO entity = loadOrThrow(id);
        if (form.getStatus() != null && !form.getStatus().equals(entity.getStatus())) {
            Short from = entity.getStatus();
            Short to = form.getStatus();
            Set<Short> allowed = ALLOWED_TRANSITIONS.getOrDefault(from, Set.of());
            if (!allowed.contains(to)) {
                throw new BizException(ResultCode.NOVEL_INVALID_STATUS_TRANSITION,
                    "状态不允许从 " + from + " 跳转到 " + to + " (允许: " + allowed + ")");
            }
        }
        if (form.getVolumeId() != null) entity.setVolumeId(form.getVolumeId());
        if (form.getChapterNo() != null) entity.setChapterNo(form.getChapterNo());
        if (form.getTitle() != null) entity.setTitle(form.getTitle());
        if (form.getSummary() != null) entity.setSummary(form.getSummary());
        if (form.getConflict() != null) entity.setConflict(form.getConflict());
        if (form.getEmotionArc() != null) entity.setEmotionArc(form.getEmotionArc());
        if (form.getKeyScenes() != null) entity.setKeyScenes(form.getKeyScenes());
        if (form.getCharactersMentioned() != null) entity.setCharactersMentioned(form.getCharactersMentioned());
        if (form.getPovCharacterId() != null) entity.setPovCharacterId(form.getPovCharacterId());
        if (form.getWordCountTarget() != null) entity.setWordCountTarget(form.getWordCountTarget());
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
        eventType = NovelConstants.EVENT_CHAPTER_OUTLINE_DELETED,
        entityType = EntityType.NOVEL_CHAPTER_OUTLINE,
        entityIdSpel = "#id",
        projectIdSpel = "#id",
        remark = "'软删除细纲 id=' + #id"
    )
    public void delete(Long id) {
        loadOrThrow(id);
        int affected = outlineMapper.deleteById(id);
        if (affected == 0) {
            throw new BizException(ResultCode.INTERNAL_ERROR, "删除失败");
        }
    }

    // ==================== DO → VO 投影 ====================

    private NovelChapterOutlineListVO toListVO(NovelChapterOutlineDO e) {
        return NovelChapterOutlineListVO.builder()
                .id(e.getId())
                .projectId(e.getProjectId())
                .outlineId(e.getOutlineId())
                .volumeId(e.getVolumeId())
                .chapterNo(e.getChapterNo())
                .title(e.getTitle())
                .emotionArc(e.getEmotionArc())
                .wordCountTarget(e.getWordCountTarget())
                .versionTag(e.getVersionTag())
                .status(e.getStatus())
                .createTime(e.getCreateTime())
                .updateTime(e.getUpdateTime())
                .build();
    }

    private NovelChapterOutlineDetailVO toDetailVO(NovelChapterOutlineDO e) {
        return NovelChapterOutlineDetailVO.builder()
                .id(e.getId())
                .projectId(e.getProjectId())
                .outlineId(e.getOutlineId())
                .volumeId(e.getVolumeId())
                .chapterNo(e.getChapterNo())
                .title(e.getTitle())
                .summary(e.getSummary())
                .conflict(e.getConflict())
                .emotionArc(e.getEmotionArc())
                .keyScenes(e.getKeyScenes())
                .charactersMentioned(e.getCharactersMentioned())
                .povCharacterId(e.getPovCharacterId())
                .wordCountTarget(e.getWordCountTarget())
                .versionTag(e.getVersionTag())
                .status(e.getStatus())
                .errorMessage(e.getErrorMessage())
                .createdBy(e.getCreatedBy())
                .updatedBy(e.getUpdatedBy())
                .createTime(e.getCreateTime())
                .updateTime(e.getUpdateTime())
                .build();
    }
}