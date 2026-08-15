package com.zzdzz.business.novel.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zzdzz.business.novel.api.dto.NovelProjectQueryDTO;
import com.zzdzz.business.novel.api.form.NovelProjectCreateFormReq;
import com.zzdzz.business.novel.api.form.NovelProjectUpdateFormReq;
import com.zzdzz.business.novel.api.vo.NovelProjectDetailVO;
import com.zzdzz.business.novel.api.vo.NovelProjectListVO;
import com.zzdzz.business.novel.persistence.entity.NovelProjectDO;
import com.zzdzz.business.novel.persistence.mapper.NovelProjectMapper;
import com.zzdzz.common.api.vo.PageResp;
import com.zzdzz.common.exception.BizException;
import com.zzdzz.common.result.ResultCode;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.stream.Collectors;

/**
 * 项目 Service（业务侧 §3 ① · P4 D-1 项目空间）。
 *
 * <p>纯 CRUD 服务，不继承 AbstractGenerationService。
 *
 * @author P4-novel-team
 */
@Service
@RequiredArgsConstructor
public class NovelProjectService {

    private final NovelProjectMapper projectMapper;

    /**
     * 分页列表查询（兼容 AdminNovelProjectController 入参 NovelProjectQueryDTO）。
     */
    public PageResp<NovelProjectListVO> list(NovelProjectQueryDTO query) {
        Long current = query.getCurrent() == null ? 1L : query.getCurrent();
        Long size = query.getSize() == null ? 20L : query.getSize();
        Page<NovelProjectDO> page = new Page<>(current, size);
        LambdaQueryWrapper<NovelProjectDO> wrapper = new LambdaQueryWrapper<>();
        if (query.getKeyword() != null && !query.getKeyword().isBlank()) {
            wrapper.and(w -> w.like(NovelProjectDO::getCode, query.getKeyword())
                .or().like(NovelProjectDO::getTitle, query.getKeyword()));
        }
        if (query.getStatus() != null) {
            wrapper.eq(NovelProjectDO::getStatus, query.getStatus());
        }
        wrapper.orderByDesc(NovelProjectDO::getUpdateTime);
        IPage<NovelProjectDO> result = projectMapper.selectPage(page, wrapper);
        List<NovelProjectListVO> records = result.getRecords().stream()
            .map(this::toListVO)
            .collect(Collectors.toList());
        return PageResp.<NovelProjectListVO>builder()
            .records(records)
            .total(result.getTotal())
            .current(current)
            .size(size)
            .build();
    }

    /**
     * 详情查询。
     */
    public NovelProjectDetailVO get(Long id) {
        NovelProjectDO entity = projectMapper.selectById(id);
        if (entity == null) {
            throw new BizException(ResultCode.NOVEL_PROJECT_NOT_FOUND);
        }
        return toDetailVO(entity);
    }

    /**
     * 创建项目。
     */
    @Transactional
    public Long create(NovelProjectCreateFormReq form) {
        NovelProjectDO entity = new NovelProjectDO();
        BeanUtils.copyProperties(form, entity);
        entity.setId(null);
        if (entity.getStatus() == null) {
            entity.setStatus((short) 0);
        }
        projectMapper.insert(entity);
        return entity.getId();
    }

    /**
     * 更新项目（含状态机校验）。
     *
     * <p>P2 Day 1 补（2026-08-13）：之前完全没做状态机，导致 shouldRejectInvalidStatusTransition 失败。
     * 状态机：
     * <pre>
     *   0=草稿 → 1=生成中 → 2=已生成 → 3=已校对 → 4=已发布
     *                    ↓
     *                    5=生成失败
     * </pre>
     */
    @Transactional
    public void update(Long id, NovelProjectUpdateFormReq form) {
        NovelProjectDO entity = projectMapper.selectById(id);
        if (entity == null) {
            throw new BizException(ResultCode.NOVEL_PROJECT_NOT_FOUND);
        }
        // 状态机校验（与 NovelOutlineService / NovelChapterService / NovelChapterOutlineService 一致）
        if (form.getStatus() != null && !form.getStatus().equals(entity.getStatus())) {
            Short from = entity.getStatus() == null ? (short) 0 : entity.getStatus();
            Short to = form.getStatus();
            java.util.Set<Short> allowed = java.util.Map.of(
                (short) 0, java.util.Set.of((short) 0, (short) 1),
                (short) 1, java.util.Set.of((short) 1, (short) 2, (short) 5),
                (short) 2, java.util.Set.of((short) 2, (short) 3),
                (short) 3, java.util.Set.of((short) 3, (short) 4),
                (short) 4, java.util.Set.of((short) 4),
                (short) 5, java.util.Set.of((short) 5, (short) 0)
            ).getOrDefault(from, java.util.Set.of());
            if (!allowed.contains(to)) {
                throw new BizException(ResultCode.NOVEL_INVALID_STATUS_TRANSITION,
                    "项目状态不允许从 " + from + " 跳转到 " + to + " (允许: " + allowed + ")");
            }
        }
        BeanUtils.copyProperties(form, entity, "id");
        projectMapper.updateById(entity);
    }

    /**
     * 删除项目（软删除）。
     */
    @Transactional
    public void delete(Long id) {
        NovelProjectDO entity = projectMapper.selectById(id);
        if (entity == null) {
            throw new BizException(ResultCode.NOVEL_PROJECT_NOT_FOUND);
        }
        projectMapper.deleteById(id);
    }

    private NovelProjectListVO toListVO(NovelProjectDO entity) {
        return NovelProjectListVO.builder()
            .id(entity.getId())
            .code(entity.getCode())
            .title(entity.getTitle())
            .genre(entity.getGenre())
            .styleGuideId(entity.getStyleGuideId())
            .targetChapterCount(entity.getTargetChapterCount())
            .targetWordCount(entity.getTargetWordCount())
            .status(entity.getStatus())
            .createTime(entity.getCreateTime())
            .updateTime(entity.getUpdateTime())
            .build();
    }

    private NovelProjectDetailVO toDetailVO(NovelProjectDO entity) {
        return NovelProjectDetailVO.builder()
            .id(entity.getId())
            .code(entity.getCode())
            .title(entity.getTitle())
            .genre(entity.getGenre())
            .styleGuideId(entity.getStyleGuideId())
            .targetChapterCount(entity.getTargetChapterCount())
            .targetWordCount(entity.getTargetWordCount())
            .description(entity.getDescription())
            .status(entity.getStatus())
            .createdBy(entity.getCreatedBy())
            .updatedBy(entity.getUpdatedBy())
            .createTime(entity.getCreateTime())
            .updateTime(entity.getUpdateTime())
            .build();
    }
}