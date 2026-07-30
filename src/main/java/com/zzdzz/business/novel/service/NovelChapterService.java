package com.zzdzz.business.novel.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.zzdzz.business.novel.api.vo.NovelChapterDetailVO;
import com.zzdzz.business.novel.api.vo.NovelChapterListVO;
import com.zzdzz.business.novel.persistence.entity.NovelChapterDO;
import com.zzdzz.business.novel.persistence.entity.NovelChapterVersionDO;
import com.zzdzz.business.novel.persistence.mapper.NovelChapterMapper;
import com.zzdzz.business.novel.persistence.mapper.NovelChapterVersionMapper;
import com.zzdzz.common.exception.BizException;
import com.zzdzz.common.result.ResultCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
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