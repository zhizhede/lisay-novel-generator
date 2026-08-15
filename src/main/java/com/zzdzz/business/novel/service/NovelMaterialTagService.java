package com.zzdzz.business.novel.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.zzdzz.business.novel.persistence.entity.NovelMaterialTagDO;
import com.zzdzz.business.novel.persistence.entity.NovelMaterialTagRelationDO;
import com.zzdzz.business.novel.persistence.mapper.NovelMaterialTagMapper;
import com.zzdzz.business.novel.persistence.mapper.NovelMaterialTagRelationMapper;
import com.zzdzz.business.novel.api.vo.MaterialTagVO;
import com.zzdzz.business.novel.service.converter.MaterialTagListConverter;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.stream.Collectors;

/**
 * 素材标签 Service（业务侧素材库）。
 */
@Service("novelMaterialTagService")
@RequiredArgsConstructor
public class NovelMaterialTagService {

    private final NovelMaterialTagMapper tagMapper;
    private final NovelMaterialTagRelationMapper tagRelationMapper;
    private final MaterialTagListConverter listConverter;   // A1 配套

    /**
     * 按范围查标签。
     */
    public List<NovelMaterialTagDO> listByScope(Short scopeType) {
        LambdaQueryWrapper<NovelMaterialTagDO> wrapper = new LambdaQueryWrapper<>();
        if (scopeType != null) {
            wrapper.eq(NovelMaterialTagDO::getScopeType, scopeType);
        }
        wrapper.orderByAsc(NovelMaterialTagDO::getId);
        return tagMapper.selectList(wrapper);
    }

    /**
     * 列表查询返回 VO（admin listTags 用，A1 配套）。
     */
    public List<MaterialTagVO> listByScopeAsVO(Short scopeType) {
        return listConverter.toListVO(listByScope(scopeType));
    }

    /**
     * 按素材 id 查标签列表（多对多反向查询）。
     */
    public List<NovelMaterialTagDO> listByMaterial(Long materialId) {
        List<Long> tagIds = tagRelationMapper.selectList(
            new LambdaQueryWrapper<NovelMaterialTagRelationDO>()
                .eq(NovelMaterialTagRelationDO::getMaterialId, materialId)
                .orderByAsc(NovelMaterialTagRelationDO::getSortOrder))
            .stream().map(NovelMaterialTagRelationDO::getTagId)
            .collect(Collectors.toList());
        if (tagIds.isEmpty()) {
            return List.of();
        }
        return tagMapper.selectBatchIds(tagIds);
    }

    /**
     * 按标签 id 查素材列表（多对多正向查询）。
     */
    public List<Long> listMaterialIdsByTag(Long tagId) {
        return tagRelationMapper.selectList(
            new LambdaQueryWrapper<NovelMaterialTagRelationDO>()
                .eq(NovelMaterialTagRelationDO::getTagId, tagId))
            .stream().map(NovelMaterialTagRelationDO::getMaterialId)
            .collect(Collectors.toList());
    }

    public Long create(NovelMaterialTagDO entity) {
        tagMapper.insert(entity);
        return entity.getId();
    }

    public void update(NovelMaterialTagDO entity) {
        tagMapper.updateById(entity);
    }

    public void delete(Long id) {
        // 先删关联
        tagRelationMapper.delete(
            new LambdaQueryWrapper<NovelMaterialTagRelationDO>()
                .eq(NovelMaterialTagRelationDO::getTagId, id));
        tagMapper.deleteById(id);
    }
}