package com.zzdzz.business.novel.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.zzdzz.business.novel.api.form.NovelChapterCreateFormReq;
import com.zzdzz.business.novel.api.form.NovelChapterUpdateFormReq;
import com.zzdzz.business.novel.api.vo.NovelChapterDetailVO;
import com.zzdzz.business.novel.api.vo.NovelChapterListVO;
import com.zzdzz.business.novel.common.NovelConstants;
import com.zzdzz.business.novel.persistence.entity.NovelChapterDO;
import com.zzdzz.business.novel.persistence.entity.NovelChapterVersionDO;
import com.zzdzz.business.novel.persistence.mapper.NovelChapterMapper;
import com.zzdzz.business.novel.persistence.mapper.NovelChapterVersionMapper;
import com.zzdzz.common.exception.BizException;
import com.zzdzz.common.result.ResultCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Set;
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
        return rows.stream().map(this::toListVO).collect(Collectors.toList());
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
        return toDetailVO(ch, content);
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

    /**
     * 发布章节：status 2（已生成） / 3（已校对）→ 4（已发布）。
     *
     * <p>P0 端到端主链路 (2026-08-14) 补：原 Service 仅允许 update 写 status=0/3，
     * 4=已发布 必须走版本快照接口（"V2 阶段补"），导致状态机 3→4 闭环缺失。
     * 这里补 {@code publish(Long id, Long operatorUserId)} 方法（V1 简化版：直接在 chapter 表 status=4，
     * current_version_id 已指向最新版本即可视为已发布快照），供 P0 端到端冒烟测试使用。
     *
     * <p>硬约束：
     * <ul>
     *   <li>必须 status=2 或 3 才能发布，其他状态非法流转</li>
     *   <li>必须 operatorUserId == createdBy（资源归属校验），否则 6309 拒访问</li>
     *   <li>乐观锁 @Version 自动校验，冲突时 affected=0 抛 INTERNAL_ERROR</li>
     * </ul>
     *
     * @param id 章节 ID
     * @param operatorUserId 当前操作人 userId（来自 AuthInterceptor 解析 JWT）
     * @throws BizException 6201 非法状态流转 / 6004 章节不存在 / 6309 非本人资源
     */
    @Transactional
    public void publish(Long id, Long operatorUserId) {
        NovelChapterDO e = loadOrThrow(id);
        if (operatorUserId == null || !operatorUserId.equals(e.getCreatedBy())) {
            throw new BizException(ResultCode.NOVEL_CHAPTER_ACCESS_DENIED,
                "无权发布他人的章节（创建人=" + e.getCreatedBy() + "）");
        }
        Short cur = e.getStatus();
        Set<Short> allowed = Set.of(
            NovelConstants.STATUS_GENERATED,
            NovelConstants.STATUS_PROOFREAD
        );
        if (cur == null || !allowed.contains(cur)) {
            throw new BizException(ResultCode.NOVEL_INVALID_STATUS_TRANSITION,
                "仅允许已生成(2) / 已校对(3) 章节发布，当前 status=" + cur);
        }
        e.setStatus(NovelConstants.STATUS_PUBLISHED);
        e.setErrorMessage(null); // 发布时清掉历史失败信息
        int affected = chapterMapper.updateById(e);
        if (affected == 0) {
            throw new BizException(ResultCode.INTERNAL_ERROR,
                "发布失败（可能乐观锁冲突或已删除）");
        }
        log.info("client publish chapter id={} prevStatus={} operator={}", id, cur, operatorUserId);
    }

    /**
     * 取消发布：status 4（已发布）→ 3（已校对）。
     *
     * <p>P0 端到端主链路 (2026-08-14) 补：与 publish 对称的反向操作，用于纠错回滚。
     */
    @Transactional
    public void unpublish(Long id, Long operatorUserId) {
        NovelChapterDO e = loadOrThrow(id);
        if (operatorUserId == null || !operatorUserId.equals(e.getCreatedBy())) {
            throw new BizException(ResultCode.NOVEL_CHAPTER_ACCESS_DENIED,
                "无权取消他人的章节（创建人=" + e.getCreatedBy() + "）");
        }
        if (e.getStatus() == null || e.getStatus() != NovelConstants.STATUS_PUBLISHED) {
            throw new BizException(ResultCode.NOVEL_INVALID_STATUS_TRANSITION,
                "仅允许已发布(4) 章节取消发布，当前 status=" + e.getStatus());
        }
        e.setStatus(NovelConstants.STATUS_PROOFREAD);
        int affected = chapterMapper.updateById(e);
        if (affected == 0) {
            throw new BizException(ResultCode.INTERNAL_ERROR,
                "取消发布失败（可能乐观锁冲突或已删除）");
        }
        log.info("client unpublish chapter id={} operator={}", id, operatorUserId);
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

    NovelChapterListVO toListVO(NovelChapterDO e) {
        return NovelChapterListVO.builder()
            .id(e.getId())
            .projectId(e.getProjectId())
            .volumeId(e.getVolumeId())
            .chapterOutlineId(e.getChapterOutlineId())
            .chapterNo(e.getChapterNo())
            .title(e.getTitle())
            .status(e.getStatus() == null ? null : e.getStatus().intValue())
            .wordCount(e.getWordCount())
            .currentVersionId(e.getCurrentVersionId())
            .currentVersionTag(e.getCurrentVersionTag())
            .errorMessage(e.getErrorMessage())
            .createTime(e.getCreateTime())
            .updateTime(e.getUpdateTime())
            .build();
    }

    NovelChapterDetailVO toDetailVO(NovelChapterDO e, String content) {
        return NovelChapterDetailVO.builder()
            .id(e.getId())
            .projectId(e.getProjectId())
            .volumeId(e.getVolumeId())
            .chapterOutlineId(e.getChapterOutlineId())
            .chapterNo(e.getChapterNo())
            .title(e.getTitle())
            .status(e.getStatus() == null ? null : e.getStatus().intValue())
            .wordCount(e.getWordCount())
            .currentVersionId(e.getCurrentVersionId())
            .currentVersionTag(e.getCurrentVersionTag())
            .content(content)
            .errorMessage(e.getErrorMessage())
            .createdBy(e.getCreatedBy())
            .updatedBy(e.getUpdatedBy())
            .createTime(e.getCreateTime())
            .updateTime(e.getUpdateTime())
            .build();
    }
}