package com.zzdzz.business.novel.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zzdzz.common.context.UserContext;
import com.zzdzz.business.novel.api.vo.NovelChapterOutlineDetailVO;
import com.zzdzz.business.novel.api.vo.NovelChapterOutlineListVO;
import com.zzdzz.business.novel.persistence.entity.NovelChapterOutlineDO;
import com.zzdzz.business.novel.persistence.mapper.NovelChapterOutlineMapper;
import com.zzdzz.business.novel.service.converter.NovelChapterOutlineDetailConverter;
import com.zzdzz.business.novel.service.converter.NovelChapterOutlineListConverter;
import com.zzdzz.common.api.vo.PageResp;
import com.zzdzz.common.exception.BizException;
import com.zzdzz.common.result.ResultCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collections;
import java.util.List;

/**
 * 章节细纲业务服务（A1 配套新建）。
 *
 * <p>P3-now 之前仅在 NovelChapterOutlineGenerationService（生成态）中有相关逻辑，
 * 但 <strong>客户端 CRUD 端点 myChapterOutlines/getMyChapterOutline 直接注入 Mapper 绕过 Service</strong>，
 * 违反 §3.2.4 红线。本 Service 专门为 CRUD 端点提供 DO → VO 投影路径。
 *
 * <p>列表查询统一走 created_by 强校验（client 只能看自己的细纲）。
 *
 * @author novel-generator
 * @since P4 (2026-08-15)
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class NovelChapterOutlineService {

    private final NovelChapterOutlineMapper chapterOutlineMapper;
    private final NovelChapterOutlineListConverter listConverter;       // A1 配套
    private final NovelChapterOutlineDetailConverter detailConverter;   // A1 配套

    /**
     * 客户端分页列表（按 created_by 强校验）。
     *
     * @param current 当前页（1 开始）
     * @param size 每页条数
     * @return 分页 PageResp&lt;ListVO&gt;
     */
    public PageResp<NovelChapterOutlineListVO> listByCreator(Long current, Long size) {
        Long userId = UserContext.getUserId();
        if (userId == null) {
            throw new BizException(ResultCode.AI_INPUT_EMPTY, "未登录或 token 无效");
        }
        Page<NovelChapterOutlineDO> page = new Page<>(current, size);
        QueryWrapper<NovelChapterOutlineDO> wrapper = new QueryWrapper<>();
        wrapper.eq("created_by", userId);
        wrapper.eq("deleted", 0);
        wrapper.orderByDesc("create_time");
        IPage<NovelChapterOutlineDO> result = chapterOutlineMapper.selectPage(page, wrapper);
        List<NovelChapterOutlineListVO> records = result.getRecords() == null
            ? Collections.emptyList()
            : listConverter.toListVO(result.getRecords());
        return PageResp.<NovelChapterOutlineListVO>builder()
            .records(records)
            .total(result.getTotal())
            .current(current)
            .size(size)
            .build();
    }

    /**
     * 客户端详情（按 created_by 强校验）。
     */
    @Transactional(readOnly = true)
    public NovelChapterOutlineDetailVO getDetail(Long id) {
        Long userId = UserContext.getUserId();
        if (userId == null) {
            throw new BizException(ResultCode.AI_INPUT_EMPTY, "未登录或 token 无效");
        }
        NovelChapterOutlineDO entity = chapterOutlineMapper.selectById(id);
        if (entity == null) {
            throw new BizException(ResultCode.NOVEL_CHAPTER_OUTLINE_NOT_FOUND, "细纲不存在或已删除");
        }
        // P4 D-14: client 端只能看自己创建的细纲
        if (entity.getCreatedBy() == null || !userId.equals(entity.getCreatedBy())) {
            throw new BizException(ResultCode.NOVEL_OUTLINE_ACCESS_DENIED, "无权查看该细纲");
        }
        return detailConverter.toVO(entity);
    }
}