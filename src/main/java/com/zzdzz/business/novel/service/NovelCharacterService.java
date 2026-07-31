package com.zzdzz.business.novel.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zzdzz.business.novel.api.dto.NovelCharacterQueryDTO;
import com.zzdzz.business.novel.api.form.NovelCharacterCreateFormReq;
import com.zzdzz.business.novel.api.form.NovelCharacterUpdateFormReq;
import com.zzdzz.business.novel.api.vo.NovelCharacterDetailVO;
import com.zzdzz.business.novel.api.vo.NovelCharacterListVO;
import com.zzdzz.business.novel.audit.AuditEvent;
import com.zzdzz.business.novel.audit.EntityType;
import com.zzdzz.business.novel.common.NovelConstants;
import com.zzdzz.business.novel.persistence.entity.NovelCharacterDO;
import com.zzdzz.business.novel.persistence.mapper.NovelCharacterMapper;
import com.zzdzz.business.novel.persistence.mapper.NovelProjectMapper;
import com.zzdzz.common.api.vo.PageResp;
import com.zzdzz.common.exception.BizException;
import com.zzdzz.common.result.ResultCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * 角色 Service（业务侧 §3 ③，纯 CRUD，不调 AI）。
 *
 * <p>角色状态机：
 * <pre>
 *   0=草稿       1=激活       2=生成中
 *   3=已校对     5=生成失败
 * </pre>
 *
 * <p>按 §3.2.4 红线，Service 出参只允许 VO/DetailDTO/QueryDTO，不暴露 DO。
 *
 * @author novel-generator
 * @since P3 Day 3.5 (2026-08-01)
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class NovelCharacterService {

    private final NovelCharacterMapper characterMapper;
    private final NovelProjectMapper projectMapper;

    // ==================== 查询 ====================

    public PageResp<NovelCharacterListVO> list(NovelCharacterQueryDTO query) {
        long current = query.getCurrent() == null || query.getCurrent() < 1 ? 1L : query.getCurrent();
        long size = query.getSize() == null || query.getSize() < 1 ? 20L : Math.min(query.getSize(), 100L);
        Page<NovelCharacterDO> page = new Page<>(current, size);
        LambdaQueryWrapper<NovelCharacterDO> w = new LambdaQueryWrapper<NovelCharacterDO>()
                .orderByDesc(NovelCharacterDO::getCreateTime);
        if (query.getProjectId() != null) {
            w.eq(NovelCharacterDO::getProjectId, query.getProjectId());
        }
        if (query.getCharacterType() != null) {
            w.eq(NovelCharacterDO::getCharacterType, query.getCharacterType());
        }
        if (query.getStatus() != null) {
            w.eq(NovelCharacterDO::getStatus, query.getStatus());
        }
        if (query.getKeyword() != null && !query.getKeyword().isBlank()) {
            String kw = query.getKeyword().trim();
            w.and(q -> q.like(NovelCharacterDO::getName, kw).or().like(NovelCharacterDO::getNickname, kw));
        }
        Page<NovelCharacterDO> res = characterMapper.selectPage(page, w);
        List<NovelCharacterListVO> records = res.getRecords().stream().map(this::toListVO).toList();
        return PageResp.<NovelCharacterListVO>builder()
                .records(records)
                .total(res.getTotal())
                .current(res.getCurrent())
                .size(res.getSize())
                .build();
    }

    public NovelCharacterDetailVO get(Long id) {
        return toDetailVO(loadOrThrow(id));
    }

    private NovelCharacterDO loadOrThrow(Long id) {
        NovelCharacterDO entity = characterMapper.selectById(id);
        if (entity == null) {
            throw new BizException(ResultCode.NOVEL_CHARACTER_NOT_FOUND, "id=" + id);
        }
        return entity;
    }

    // ==================== 创建 ====================

    @Transactional
    @AuditEvent(
        eventType = NovelConstants.EVENT_CHARACTER_CREATED,
        entityType = EntityType.NOVEL_CHARACTER,
        entityIdSpel = "#result",
        projectIdSpel = "#result",
        remark = "'创建角色: ' + #form.name"
    )
    public Long create(NovelCharacterCreateFormReq form) {
        // 项目存在性校验（避免孤儿角色）
        if (projectMapper.selectById(form.getProjectId()) == null) {
            throw new BizException(ResultCode.NOVEL_PROJECT_NOT_FOUND, "projectId=" + form.getProjectId());
        }
        NovelCharacterDO entity = new NovelCharacterDO();
        entity.setProjectId(form.getProjectId());
        entity.setName(form.getName());
        entity.setNickname(form.getNickname());
        entity.setCharacterType(form.getCharacterType());
        entity.setAppearance(form.getAppearance());
        entity.setPersonality(form.getPersonality());
        entity.setSpeechStyle(form.getSpeechStyle());
        entity.setBackground(form.getBackground());
        entity.setMotivation(form.getMotivation());
        entity.setArcSummary(form.getArcSummary());
        entity.setIsAlive((short) 1);  // 默认存活
        entity.setStatus(NovelConstants.STATUS_DRAFT);
        characterMapper.insert(entity);
        return entity.getId();
    }

    // ==================== 更新 ====================

    @Transactional
    @AuditEvent(
        eventType = NovelConstants.EVENT_CHARACTER_UPDATED,
        entityType = EntityType.NOVEL_CHARACTER,
        entityIdSpel = "#id",
        projectIdSpel = "#id",
        remark = "'更新角色 id=' + #id"
    )
    public void update(Long id, NovelCharacterUpdateFormReq form) {
        NovelCharacterDO entity = loadOrThrow(id);
        if (form.getName() != null) entity.setName(form.getName());
        if (form.getNickname() != null) entity.setNickname(form.getNickname());
        if (form.getCharacterType() != null) entity.setCharacterType(form.getCharacterType());
        if (form.getAppearance() != null) entity.setAppearance(form.getAppearance());
        if (form.getPersonality() != null) entity.setPersonality(form.getPersonality());
        if (form.getSpeechStyle() != null) entity.setSpeechStyle(form.getSpeechStyle());
        if (form.getBackground() != null) entity.setBackground(form.getBackground());
        if (form.getMotivation() != null) entity.setMotivation(form.getMotivation());
        if (form.getArcSummary() != null) entity.setArcSummary(form.getArcSummary());
        if (form.getIsAlive() != null) entity.setIsAlive(form.getIsAlive());
        if (form.getDeathChapterId() != null) entity.setDeathChapterId(form.getDeathChapterId());
        if (form.getStatus() != null) entity.setStatus(form.getStatus());
        int affected = characterMapper.updateById(entity);
        if (affected == 0) {
            throw new BizException(ResultCode.INTERNAL_ERROR, "更新失败（可能版本冲突或已删除）");
        }
    }

    // ==================== 删除 ====================

    @Transactional
    @AuditEvent(
        eventType = NovelConstants.EVENT_CHARACTER_DELETED,
        entityType = EntityType.NOVEL_CHARACTER,
        entityIdSpel = "#id",
        projectIdSpel = "#id",
        remark = "'软删除角色 id=' + #id"
    )
    public void delete(Long id) {
        loadOrThrow(id);
        int affected = characterMapper.deleteById(id);
        if (affected == 0) {
            throw new BizException(ResultCode.INTERNAL_ERROR, "删除失败");
        }
    }

    // ==================== DO → VO 投影 ====================

    private NovelCharacterListVO toListVO(NovelCharacterDO e) {
        return NovelCharacterListVO.builder()
                .id(e.getId())
                .projectId(e.getProjectId())
                .name(e.getName())
                .nickname(e.getNickname())
                .characterType(e.getCharacterType())
                .status(e.getStatus())
                .createTime(e.getCreateTime())
                .updateTime(e.getUpdateTime())
                .build();
    }

    private NovelCharacterDetailVO toDetailVO(NovelCharacterDO e) {
        return NovelCharacterDetailVO.builder()
                .id(e.getId())
                .projectId(e.getProjectId())
                .name(e.getName())
                .nickname(e.getNickname())
                .characterType(e.getCharacterType())
                .appearance(e.getAppearance())
                .personality(e.getPersonality())
                .speechStyle(e.getSpeechStyle())
                .background(e.getBackground())
                .motivation(e.getMotivation())
                .arcSummary(e.getArcSummary())
                .isAlive(e.getIsAlive())
                .deathChapterId(e.getDeathChapterId())
                .status(e.getStatus())
                .createdBy(e.getCreatedBy())
                .updatedBy(e.getUpdatedBy())
                .createTime(e.getCreateTime())
                .updateTime(e.getUpdateTime())
                .build();
    }
}