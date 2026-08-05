package com.zzdzz.business.novel.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zzdzz.business.novel.api.form.MaterialCreateFormReq;
import com.zzdzz.business.novel.api.form.MaterialUpdateFormReq;
import com.zzdzz.business.novel.api.vo.MaterialDetailVO;
import com.zzdzz.business.novel.api.vo.MaterialListVO;
import com.zzdzz.business.novel.persistence.entity.NovelMaterialDO;
import com.zzdzz.business.novel.persistence.entity.NovelMaterialTagDO;
import com.zzdzz.business.novel.persistence.entity.NovelMaterialTagRelationDO;
import com.zzdzz.business.novel.persistence.mapper.NovelMaterialMapper;
import com.zzdzz.business.novel.persistence.mapper.NovelMaterialTagRelationMapper;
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
 * 素材主表 Service（业务侧素材库）。
 *
 * <p>支持 11 类目（CHARACTER / SCENE / PLOT / FORESHADOW / WORLDBUILDING / DIALOGUE / QUOTE / SETTING / ITEM / MAGIC_SCROLL / WEAPON）。
 *
 * <p>标签管理：
 * <ul>
 *   <li>写入素材时同步写入 {@code material_tag_relation}（多对多）</li>
 *   <li>删除素材时同步清理关联</li>
 *   <li>使用次数 {@code use_count} 自动累加</li>
 * </ul>
 */
@Service("novelMaterialService")
@RequiredArgsConstructor
public class NovelMaterialService {

    private final NovelMaterialMapper materialMapper;
    private final NovelMaterialTagRelationMapper tagRelationMapper;
    private final NovelMaterialTagService materialTagService;

    /**
     * 分页列表查询。
     */
    public PageResp<MaterialListVO> list(Integer pageNo, Integer pageSize, Long projectId,
                                          String type, String keyword, Short visibility) {
        Page<NovelMaterialDO> page = new Page<>(pageNo == null ? 1 : pageNo, pageSize == null ? 20 : pageSize);
        LambdaQueryWrapper<NovelMaterialDO> wrapper = new LambdaQueryWrapper<>();
        if (projectId != null) {
            wrapper.eq(NovelMaterialDO::getProjectId, projectId);
        }
        if (type != null && !type.isBlank()) {
            wrapper.eq(NovelMaterialDO::getType, type);
        }
        if (visibility != null) {
            wrapper.eq(NovelMaterialDO::getVisibility, visibility);
        }
        if (keyword != null && !keyword.isBlank()) {
            wrapper.and(w -> w.like(NovelMaterialDO::getTitle, keyword)
                .or().like(NovelMaterialDO::getSummary, keyword));
        }
        wrapper.orderByDesc(NovelMaterialDO::getUpdateTime);
        IPage<NovelMaterialDO> result = materialMapper.selectPage(page, wrapper);
        List<MaterialListVO> records = result.getRecords().stream()
            .map(this::toListVO).collect(Collectors.toList());
        return PageResp.<MaterialListVO>builder()
            .records(records)
            .total(result.getTotal())
            .current((long) pageNo)
            .size((long) pageSize)
            .build();
    }

    /**
     * 详情查询（含标签列表）。
     */
    public MaterialDetailVO getDetail(Long id) {
        NovelMaterialDO entity = materialMapper.selectById(id);
        if (entity == null) {
            throw new BizException(ResultCode.NOVEL_PROJECT_NOT_FOUND, "素材 id=" + id + " 不存在");
        }
        MaterialDetailVO vo = toDetailVO(entity);
        List<NovelMaterialTagDO> tags = materialTagService.listByMaterial(id);
        List<com.zzdzz.business.novel.api.vo.MaterialTagVO> tagVOs = tags.stream().map(t ->
            com.zzdzz.business.novel.api.vo.MaterialTagVO.builder()
                .id(t.getId()).code(t.getCode()).name(t.getName())
                .color(t.getColor()).build()).collect(Collectors.toList());
        return vo.toBuilder().tags(tagVOs).build();
    }

    /**
     * 创建素材（含标签关联）。
     */
    @Transactional
    public Long create(MaterialCreateFormReq form) {
        NovelMaterialDO entity = new NovelMaterialDO();
        BeanUtils.copyProperties(form, entity);
        entity.setId(null);
        if (entity.getStatus() == null) {
            entity.setStatus((short) 0);
        }
        if (entity.getUseCount() == null) {
            entity.setUseCount(0);
        }
        materialMapper.insert(entity);

        if (form.getTagIds() != null) {
            bindTags(entity.getId(), form.getTagIds());
        }
        return entity.getId();
    }

    /**
     * 更新素材（含标签重绑）。
     */
    @Transactional
    public void update(Long id, MaterialUpdateFormReq form) {
        NovelMaterialDO entity = materialMapper.selectById(id);
        if (entity == null) {
            throw new BizException(ResultCode.NOVEL_PROJECT_NOT_FOUND, "素材 id=" + id + " 不存在");
        }
        BeanUtils.copyProperties(form, entity, "id");
        materialMapper.updateById(entity);

        if (form.getTagIds() != null) {
            // 重新绑定：先删后插
            tagRelationMapper.delete(new LambdaQueryWrapper<NovelMaterialTagRelationDO>()
                .eq(NovelMaterialTagRelationDO::getMaterialId, id));
            bindTags(id, form.getTagIds());
        }
    }

    /**
     * 删除素材（含关联清理）。
     */
    @Transactional
    public void delete(Long id) {
        tagRelationMapper.delete(new LambdaQueryWrapper<NovelMaterialTagRelationDO>()
            .eq(NovelMaterialTagRelationDO::getMaterialId, id));
        materialMapper.deleteById(id);
    }

    /**
     * 绑定标签到素材。
     */
    private void bindTags(Long materialId, List<Long> tagIds) {
        for (int i = 0; i < tagIds.size(); i++) {
            NovelMaterialTagRelationDO rel = new NovelMaterialTagRelationDO();
            rel.setMaterialId(materialId);
            rel.setTagId(tagIds.get(i));
            rel.setSortOrder((short) i);
            tagRelationMapper.insert(rel);
        }
    }

    private MaterialListVO toListVO(NovelMaterialDO e) {
        return MaterialListVO.builder()
            .id(e.getId()).code(e.getCode()).title(e.getTitle()).type(e.getType())
            .categoryId(e.getCategoryId()).summary(e.getSummary())
            .projectId(e.getProjectId()).visibility(e.getVisibility())
            .status(e.getStatus()).useCount(e.getUseCount())
            .updateTime(e.getUpdateTime())
            .build();
    }

    private MaterialDetailVO toDetailVO(NovelMaterialDO e) {
        return MaterialDetailVO.builder()
            .id(e.getId()).code(e.getCode()).title(e.getTitle()).type(e.getType())
            .categoryId(e.getCategoryId()).summary(e.getSummary())
            .content(e.getContent()).payload(e.getPayload()).keywords(e.getKeywords())
            .sourceType(e.getSourceType()).sourceRef(e.getSourceRef())
            .projectId(e.getProjectId()).visibility(e.getVisibility())
            .status(e.getStatus()).useCount(e.getUseCount())
            .lastUsedTime(e.getLastUsedTime())
            .createTime(e.getCreateTime())
            .updateTime(e.getUpdateTime())
            .build();
    }
}