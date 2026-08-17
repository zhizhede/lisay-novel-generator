package com.zzdzz.business.novel.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zzdzz.business.novel.api.dto.NovelProjectQueryDTO;
import com.zzdzz.business.novel.api.form.NovelProjectCreateFormReq;
import com.zzdzz.business.novel.api.form.NovelProjectUpdateFormReq;
import com.zzdzz.business.novel.api.vo.NovelProjectDetailVO;
import com.zzdzz.business.novel.api.vo.NovelProjectListVO;
import com.zzdzz.business.novel.common.NovelConstants;
import com.zzdzz.business.novel.persistence.entity.NovelProjectDO;
import com.zzdzz.business.novel.persistence.mapper.NovelProjectMapper;
import com.zzdzz.business.novel.service.converter.NovelProjectDetailConverter;
import com.zzdzz.business.novel.service.converter.NovelProjectListConverter;
import com.zzdzz.common.api.vo.PageResp;
import com.zzdzz.common.context.UserContext;
import com.zzdzz.common.exception.BizException;
import com.zzdzz.common.result.ResultCode;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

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
    private final NovelProjectListConverter listConverter;       // A1 配套
    private final NovelProjectDetailConverter detailConverter;   // A1 配套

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
        List<NovelProjectListVO> records = listConverter.toListVO(result.getRecords());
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
        return detailConverter.toVO(entity);
    }

    /**
     * 客户端分页列表（按 created_by 强校验，A1 配套）。
     */
    public PageResp<NovelProjectListVO> listByCreator(Long current, Long size) {
        Long userId = UserContext.getUserId();
        if (userId == null) {
            throw new BizException(ResultCode.AI_INPUT_EMPTY, "未登录或 token 无效");
        }
        Page<NovelProjectDO> page = new Page<>(current, size);
        LambdaQueryWrapper<NovelProjectDO> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(NovelProjectDO::getCreatedBy, userId);
        wrapper.orderByDesc(NovelProjectDO::getUpdateTime);
        IPage<NovelProjectDO> result = projectMapper.selectPage(page, wrapper);
        List<NovelProjectListVO> records = listConverter.toListVO(result.getRecords());
        return PageResp.<NovelProjectListVO>builder()
            .records(records)
            .total(result.getTotal())
            .current(current)
            .size(size)
            .build();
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
     * 状态机白名单（参照 NovelOutlineService.ALLOWED_TRANSITIONS）。
     * key = 当前状态, value = 允许跳转到的状态集合。
     * PUBLISHED(4) 是终态,不可回退;FAILED(5) 允许回到 DRAFT(0) 重试。
     */
    private static final Map<Short, Set<Short>> ALLOWED_TRANSITIONS = new HashMap<>();
    static {
        ALLOWED_TRANSITIONS.put(NovelConstants.STATUS_DRAFT, Set.of(
                NovelConstants.STATUS_GENERATING, NovelConstants.STATUS_GENERATION_FAILED));
        ALLOWED_TRANSITIONS.put(NovelConstants.STATUS_GENERATING, Set.of(
                NovelConstants.STATUS_GENERATED, NovelConstants.STATUS_GENERATION_FAILED, NovelConstants.STATUS_DRAFT));
        ALLOWED_TRANSITIONS.put(NovelConstants.STATUS_GENERATED, Set.of(
                NovelConstants.STATUS_PROOFREAD, NovelConstants.STATUS_DRAFT));
        ALLOWED_TRANSITIONS.put(NovelConstants.STATUS_PROOFREAD, Set.of(
                NovelConstants.STATUS_PUBLISHED, NovelConstants.STATUS_DRAFT));
        ALLOWED_TRANSITIONS.put(NovelConstants.STATUS_PUBLISHED, Set.of());  // 终态
        ALLOWED_TRANSITIONS.put(NovelConstants.STATUS_GENERATION_FAILED, Set.of(
                NovelConstants.STATUS_DRAFT, NovelConstants.STATUS_GENERATING));
    }

    /**
     * 更新项目（含状态机校验）。
     */
    @Transactional
    public void update(Long id, NovelProjectUpdateFormReq form) {
        NovelProjectDO entity = projectMapper.selectById(id);
        if (entity == null) {
            throw new BizException(ResultCode.NOVEL_PROJECT_NOT_FOUND);
        }
        // 状态机校验：只有当 form.status 显式传入且与当前不同才校验
        // (PUT 是部分更新,客户端可能只改 title 不改 status,这种调用必须放行)
        Short formStatus = form.getStatus();
        if (formStatus != null && !formStatus.equals(entity.getStatus())) {
            Set<Short> allowed = ALLOWED_TRANSITIONS.getOrDefault(entity.getStatus(), Set.of());
            if (!allowed.contains(formStatus)) {
                throw new BizException(ResultCode.NOVEL_INVALID_STATUS_TRANSITION,
                        "from " + entity.getStatus() + " to " + formStatus + " not allowed");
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

    /**
     * 客户端按 id 查详情（带 created_by 强校验，A1 深修复）。
     * 替代 ClientNovelController 端的 ensureOwned + Mapper 调用。
     */
    public NovelProjectDetailVO getByCreator(Long id) {
        NovelProjectDO entity = projectMapper.selectById(id);
        ensureOwnedByCreator(entity, ResultCode.NOVEL_PROJECT_NOT_FOUND,
            ResultCode.NOVEL_PROJECT_ACCESS_DENIED, "项目");
        return detailConverter.toVO(entity);
    }

    /**
     * 客户端更新项目（带 created_by 强校验，A1 深修复）。
     */
    @Transactional
    public void updateByCreator(Long id, NovelProjectUpdateFormReq form) {
        NovelProjectDO entity = projectMapper.selectById(id);
        ensureOwnedByCreator(entity, ResultCode.NOVEL_PROJECT_NOT_FOUND,
            ResultCode.NOVEL_PROJECT_ACCESS_DENIED, "项目");
        BeanUtils.copyProperties(form, entity, "id");
        projectMapper.updateById(entity);
    }

    /**
     * 客户端删除项目（带 created_by 强校验，A1 深修复）。
     */
    @Transactional
    public void deleteByCreator(Long id) {
        NovelProjectDO entity = projectMapper.selectById(id);
        ensureOwnedByCreator(entity, ResultCode.NOVEL_PROJECT_NOT_FOUND,
            ResultCode.NOVEL_PROJECT_ACCESS_DENIED, "项目");
        projectMapper.deleteById(id);
    }

    /**
     * 校验实体存在 + 软删除状态 + created_by == currentUserId。
     * <p>提取自 ClientNovelController.ensureOwned，迁移到 Service 层（A1 深修复）。
     */
    private void ensureOwnedByCreator(NovelProjectDO entity, ResultCode notFound,
                                       ResultCode accessDenied, String entityName) {
        if (entity == null || entity.getDeleted() != null && entity.getDeleted() != 0) {
            throw new BizException(notFound, entityName + "不存在或已删除");
        }
        Long userId = UserContext.getUserId();
        // createdBy 是 Long(userId)，必须 Long.equals(Long)；String.equals(Long) 恒 false 会误杀本人
        if (userId == null || !userId.equals(entity.getCreatedBy())) {
            throw new BizException(accessDenied, "无权操作他人的" + entityName);
        }
    }

}