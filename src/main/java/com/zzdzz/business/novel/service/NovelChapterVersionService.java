package com.zzdzz.business.novel.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.zzdzz.business.novel.api.vo.NovelChapterVersionDetailVO;
import com.zzdzz.business.novel.api.vo.NovelChapterVersionListVO;
import com.zzdzz.business.novel.persistence.entity.NovelChapterVersionDO;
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
 * 章节版本业务服务（V1：只读）。
 *
 * <p>用于：1) 评审/对比多版本；2) 回滚到旧版本（V2 演进）。
 *
 * @author novel-generator
 * @since P3 Day 1 (2026-07-31)
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class NovelChapterVersionService {

    private final NovelChapterVersionMapper chapterVersionMapper;

    /**
     * 列出章节下所有版本（按 createTime 升序，V1 简化：所有版本）。
     */
    @Transactional(readOnly = true)
    public List<NovelChapterVersionListVO> listByChapter(Long chapterId) {
        if (chapterId == null) {
            throw new BizException(ResultCode.BAD_REQUEST, "chapterId 必填");
        }
        LambdaQueryWrapper<NovelChapterVersionDO> q = new LambdaQueryWrapper<NovelChapterVersionDO>()
            .eq(NovelChapterVersionDO::getChapterId, chapterId)
            .orderByAsc(NovelChapterVersionDO::getCreateTime);
        List<NovelChapterVersionDO> rows = chapterVersionMapper.selectList(q);
        return rows.stream().map(this::toListVO).collect(Collectors.toList());
    }

    /**
     * 单版本详情（含完整 content + generationParams）。
     */
    @Transactional(readOnly = true)
    public NovelChapterVersionDetailVO getDetail(Long versionId) {
        NovelChapterVersionDO v = chapterVersionMapper.selectById(versionId);
        if (v == null) {
            throw new BizException(ResultCode.NOVEL_CHAPTER_VERSION_NOT_FOUND);
        }
        return toDetailVO(v);
    }

    // ------------------------------------------------------------------
    // 内部工具
    // ------------------------------------------------------------------

    NovelChapterVersionListVO toListVO(NovelChapterVersionDO e) {
        return NovelChapterVersionListVO.builder()
            .id(e.getId())
            .chapterId(e.getChapterId())
            .versionTag(e.getVersionTag())
            .wordCount(e.getWordCount())
            .isUserEdited(e.getIsUserEdited() == null ? null : e.getIsUserEdited().intValue())
            .modelCode(e.getModelCode())
            .status(e.getStatus() == null ? null : e.getStatus().intValue())
            .createTime(e.getCreateTime())
            .build();
    }

    NovelChapterVersionDetailVO toDetailVO(NovelChapterVersionDO e) {
        return NovelChapterVersionDetailVO.builder()
            .id(e.getId())
            .chapterId(e.getChapterId())
            .versionTag(e.getVersionTag())
            .wordCount(e.getWordCount())
            .isUserEdited(e.getIsUserEdited() == null ? null : e.getIsUserEdited().intValue())
            .modelCode(e.getModelCode())
            .generationParams(e.getGenerationParams())
            .userFeedback(e.getUserFeedback())
            .status(e.getStatus() == null ? null : e.getStatus().intValue())
            .content(e.getContent())
            .createdBy(e.getCreatedBy())
            .createTime(e.getCreateTime())
            .updateTime(e.getUpdateTime())
            .build();
    }
}