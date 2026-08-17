package com.zzdzz.business.novel.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zzdzz.business.novel.api.form.NovelChapterCreateFormReq;
import com.zzdzz.business.novel.api.form.NovelChapterUpdateFormReq;
import com.zzdzz.business.novel.api.vo.NovelChapterDetailVO;
import com.zzdzz.business.novel.api.vo.NovelChapterListVO;
import com.zzdzz.business.novel.persistence.entity.NovelChapterDO;
import com.zzdzz.business.novel.persistence.entity.NovelChapterVersionDO;
import com.zzdzz.business.novel.persistence.mapper.NovelChapterMapper;
import com.zzdzz.business.novel.persistence.mapper.NovelChapterVersionMapper;
import com.zzdzz.business.novel.service.converter.NovelChapterDetailConverter;
import com.zzdzz.business.novel.service.converter.NovelChapterListConverter;
import com.zzdzz.common.api.vo.PageResp;
import com.zzdzz.common.exception.BizException;
import com.zzdzz.common.result.ResultCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.stream.Collectors;

/**
 * 章节业务服务（V1：只读）。
 *
 * <p>V1 仅暴露查询能力：listByProject / getDetail。章节生成 / 发布 / 编辑留给后续阶段。
 *
 * <p>字段映射策略：
 * <ul>
 *   <li>ListVO 不含 content（content 可能 MB 级）</li>
 *   <li>DetailVO 含 content —— 通过 {@code current_version_id} 单独查 {@code chapter_version.content}</li>
 * </ul>
 *
 * @author novel-generator
 * @since P3 Day 1 (2026-07-31)
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class NovelChapterService {

    private final NovelChapterMapper chapterMapper;
    private final NovelChapterVersionMapper chapterVersionMapper;
    private final NovelChapterListConverter listConverter;       // A1 配套
    private final NovelChapterDetailConverter detailConverter;   // A1 配套

    /**
     * 列出项目下章节（按 chapterNo 升序）。
     *
     * @param projectId 项目 ID（必填）
     * @param volumeId  卷 ID 过滤（可选；null = 不过滤）
     * @param status    状态过滤（可选；null = 不过滤）
     */
    @Transactional(readOnly = true)
    public List<NovelChapterListVO> listByProject(Long projectId, Long volumeId, Integer status) {
        if (projectId == null) {
            throw new BizException(ResultCode.BAD_REQUEST, "projectId 必填");
        }
        LambdaQueryWrapper<NovelChapterDO> q = new LambdaQueryWrapper<NovelChapterDO>()
            .eq(NovelChapterDO::getProjectId, projectId)
            .orderByAsc(NovelChapterDO::getChapterNo);
        if (volumeId != null) {
            q.eq(NovelChapterDO::getVolumeId, volumeId);
        }
        if (status != null) {
            q.eq(NovelChapterDO::getStatus, status);
        }
        List<NovelChapterDO> rows = chapterMapper.selectList(q);
        return listConverter.toListVO(rows);
    }

    /**
     * 章节详情（含当前激活版本 content）。
     */
    @Transactional(readOnly = true)
    public NovelChapterDetailVO getDetail(Long chapterId) {
        NovelChapterDO ch = loadOrThrow(chapterId);
        String content = null;
        if (ch.getCurrentVersionId() != null) {
            NovelChapterVersionDO ver = chapterVersionMapper.selectById(ch.getCurrentVersionId());
            if (ver != null) {
                content = ver.getContent();
            }
        }
        // A1 配套：基础字段走 Converter，content 走 toBuilder 二次填充（@Value 不可变）
        NovelChapterDetailVO base = detailConverter.toVO(ch);
        return content == null ? base : base.toBuilder().content(content).build();
    }

    // ═══════════════════════════════════════════════════════════════
    //  P4 CRUD：手工录入 / 编辑 / 删除章节（仅草稿/已校对状态可改）
    //  status=4（已发布）一律拒绝，需走版本快照（V2 补）。
    // ═══════════════════════════════════════════════════════════════

    @Transactional
    public Long create(NovelChapterCreateFormReq form) {
        if (form.getProjectId() == null) {
            throw new BizException(ResultCode.BAD_REQUEST, "projectId 必填");
        }
        NovelChapterDO e = new NovelChapterDO();
        BeanUtils.copyProperties(form, e);
        e.setId(null);
        if (e.getStatus() == null) {
            e.setStatus((short) 0);
        }
        if (e.getWordCount() == null && form.getContent() != null) {
            e.setWordCount(form.getContent().length());
        }
        chapterMapper.insert(e);
        log.info("client create chapter id={} projectId={} chapterNo={}",
                e.getId(), e.getProjectId(), e.getChapterNo());
        return e.getId();
    }

    @Transactional
    public void update(Long id, NovelChapterUpdateFormReq form) {
        NovelChapterDO e = loadOrThrow(id);
        // 硬约束：status=4（已发布）不可改，需走版本快照
        if (e.getStatus() != null && e.getStatus() == 4) {
            throw new BizException(ResultCode.NOVEL_INVALID_STATUS_TRANSITION,
                    "已发布章节不可直接修改，请走版本快照接口（V2 阶段补）");
        }
        if (form.getTitle() != null) e.setTitle(form.getTitle());
        if (form.getContent() != null) {
            e.setContent(form.getContent());
            e.setWordCount(form.getContent().length());
        } else if (form.getWordCount() != null) {
            e.setWordCount(form.getWordCount());
        }
        if (form.getChapterNo() != null) e.setChapterNo(form.getChapterNo());
        if (form.getVolumeId() != null) e.setVolumeId(form.getVolumeId());
        if (form.getChapterOutlineId() != null) e.setChapterOutlineId(form.getChapterOutlineId());
        if (form.getStatus() != null) {
            Short to = Short.parseShort(form.getStatus());
            // 仅允许 0(草稿) / 3(已校对) 直写，其他被 service 拒绝
            if (to != 0 && to != 3) {
                throw new BizException(ResultCode.NOVEL_INVALID_STATUS_TRANSITION,
                        "仅允许 0(草稿) / 3(已校对) 状态直写，其他状态由 AI 生成流程管理");
            }
            e.setStatus(to);
        }
        int affected = chapterMapper.updateById(e);
        if (affected == 0) {
            throw new BizException(ResultCode.INTERNAL_ERROR, "更新失败（可能版本冲突或已删除）");
        }
        log.info("client update chapter id={} status={}", id, e.getStatus());
    }

    @Transactional
    public void delete(Long id) {
        NovelChapterDO e = loadOrThrow(id);
        if (e.getStatus() != null && e.getStatus() == 4) {
            throw new BizException(ResultCode.NOVEL_INVALID_STATUS_TRANSITION,
                    "已发布章节不可直接删除，请走归档流程");
        }
        int affected = chapterMapper.deleteById(id);
        if (affected == 0) {
            throw new BizException(ResultCode.INTERNAL_ERROR, "删除失败");
        }
        log.info("client delete chapter id={}", id);
    }

    /**
     * 客户端按 id 查详情（带 created_by 强校验，A1 深修复）。
     */
    public NovelChapterDetailVO getByCreator(Long id) {
        NovelChapterDO entity = chapterMapper.selectById(id);
        ensureOwnedByCreator(entity, ResultCode.NOVEL_CHAPTER_NOT_FOUND,
            ResultCode.NOVEL_CHAPTER_ACCESS_DENIED, "章节");
        // 当前激活版本 content（与 getDetail 保持一致）
        String content = null;
        if (entity.getCurrentVersionId() != null) {
            NovelChapterVersionDO ver = chapterVersionMapper.selectById(entity.getCurrentVersionId());
            if (ver != null) {
                content = ver.getContent();
            }
        }
        NovelChapterDetailVO base = detailConverter.toVO(entity);
        return content == null ? base : base.toBuilder().content(content).build();
    }

    /**
     * 客户端更新章节（带 created_by 强校验，A1 深修复）。
     */
    @Transactional
    public void updateByCreator(Long id, NovelChapterUpdateFormReq form) {
        NovelChapterDO entity = chapterMapper.selectById(id);
        ensureOwnedByCreator(entity, ResultCode.NOVEL_CHAPTER_NOT_FOUND,
            ResultCode.NOVEL_CHAPTER_ACCESS_DENIED, "章节");
        BeanUtils.copyProperties(form, entity, "id", "projectId", "version", "createdBy", "createTime");
        chapterMapper.updateById(entity);
    }

    /**
     * 客户端删除章节（带 created_by 强校验，A1 深修复，含已发布不可删业务规则）。
     */
    @Transactional
    public void deleteByCreator(Long id) {
        NovelChapterDO e = chapterMapper.selectById(id);
        ensureOwnedByCreator(e, ResultCode.NOVEL_CHAPTER_NOT_FOUND,
            ResultCode.NOVEL_CHAPTER_ACCESS_DENIED, "章节");
        if (e.getStatus() != null && e.getStatus() == 4) {
            throw new BizException(ResultCode.NOVEL_INVALID_STATUS_TRANSITION,
                    "已发布章节不可直接删除，请走归档流程");
        }
        int affected = chapterMapper.deleteById(id);
        if (affected == 0) {
            throw new BizException(ResultCode.INTERNAL_ERROR, "删除失败");
        }
        log.info("client delete chapter id={}", id);
    }

    /**
     * 校验实体存在 + 软删除状态 + created_by == currentUserId。
     */
    private void ensureOwnedByCreator(NovelChapterDO entity, ResultCode notFound,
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

    /**
     * 客户端分页列表（按 created_by 强校验，A1 配套）。
     */
    public PageResp<NovelChapterListVO> listByCreator(Long current, Long size) {
        Long userId = com.zzdzz.common.context.UserContext.getUserId();
        if (userId == null) {
            throw new BizException(ResultCode.AI_INPUT_EMPTY, "未登录或 token 无效");
        }
        Page<NovelChapterDO> page = new Page<>(current, size);
        LambdaQueryWrapper<NovelChapterDO> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(NovelChapterDO::getCreatedBy, userId);
        wrapper.orderByDesc(NovelChapterDO::getUpdateTime);
        IPage<NovelChapterDO> res = chapterMapper.selectPage(page, wrapper);
        List<NovelChapterListVO> records = listConverter.toListVO(res.getRecords());
        return PageResp.<NovelChapterListVO>builder()
            .records(records)
            .total(res.getTotal())
            .current(current)
            .size(size)
            .build();
    }

    // ------------------------------------------------------------------
    // 内部工具
    // ------------------------------------------------------------------

    NovelChapterDO loadOrThrow(Long id) {
        NovelChapterDO ch = chapterMapper.selectById(id);
        if (ch == null) {
            throw new BizException(ResultCode.NOVEL_CHAPTER_NOT_FOUND);
        }
        return ch;
    }

    }