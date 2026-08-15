package com.zzdzz.business.novel.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.zzdzz.business.novel.persistence.entity.NovelMaterialCategoryDO;
import com.zzdzz.business.novel.persistence.mapper.NovelMaterialCategoryMapper;
import com.zzdzz.business.novel.service.converter.NovelMaterialCategoryListConverter;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.stream.Collectors;

/**
 * 素材分类 Service（业务侧素材库）。
 *
 * <p>提供分类树的 CRUD 与查询（11 顶层类目 + 7 世界观子分类）。
 */
@Service("novelMaterialCategoryService")
@RequiredArgsConstructor
public class NovelMaterialCategoryService {

    private final NovelMaterialCategoryMapper categoryMapper;
    private final NovelMaterialCategoryListConverter listConverter;   // A1 配套

    /**
     * 按父 id 列出子分类（含顶层 parent_id IS NULL）。
     */
    public List<NovelMaterialCategoryDO> listByParent(Long parentId) {
        LambdaQueryWrapper<NovelMaterialCategoryDO> wrapper = new LambdaQueryWrapper<>();
        if (parentId == null) {
            wrapper.isNull(NovelMaterialCategoryDO::getParentId);
        } else {
            wrapper.eq(NovelMaterialCategoryDO::getParentId, parentId);
        }
        wrapper.orderByAsc(NovelMaterialCategoryDO::getSortOrder);
        return categoryMapper.selectList(wrapper);
    }

    /**
     * 全部分类（顶层 + 子分类，按 sort 排序）。
     */
    public List<NovelMaterialCategoryDO> listAll() {
        return categoryMapper.selectList(
            new LambdaQueryWrapper<NovelMaterialCategoryDO>()
                .orderByAsc(NovelMaterialCategoryDO::getSortOrder)
                .orderByAsc(NovelMaterialCategoryDO::getId));
    }

    /**
     * 列表查询返回 VO（admin listAllCategories 用，A1 配套）。
     * 内部递归构建 tree 仍依赖 listAll() 返回 DO。
     */
    public java.util.List<com.zzdzz.business.novel.api.vo.NovelMaterialCategoryListVO> listAllAsVO() {
        return listConverter.toListVO(listAll());
    }

    /**
     * 按 code 查询（业务 code 唯一）。
     */
    public NovelMaterialCategoryDO getByCode(String code) {
        return categoryMapper.selectOne(
            new LambdaQueryWrapper<NovelMaterialCategoryDO>()
                .eq(NovelMaterialCategoryDO::getCode, code)
                .last("LIMIT 1"));
    }

    public Long create(NovelMaterialCategoryDO entity) {
        categoryMapper.insert(entity);
        return entity.getId();
    }

    public void update(NovelMaterialCategoryDO entity) {
        categoryMapper.updateById(entity);
    }

    public void delete(Long id) {
        categoryMapper.deleteById(id);
    }

    /**
     * 构建分类树（顶层 → 子层级）。
     */
    public List<MaterialCategoryTreeNode> listTree() {
        List<NovelMaterialCategoryDO> all = listAll();
        return buildTree(all, null);
    }

    private List<MaterialCategoryTreeNode> buildTree(List<NovelMaterialCategoryDO> all, Long parentId) {
        return all.stream()
            .filter(c -> (parentId == null && c.getParentId() == null)
                || (parentId != null && parentId.equals(c.getParentId())))
            .map(c -> MaterialCategoryTreeNode.builder()
                .id(c.getId())
                .code(c.getCode())
                .name(c.getName())
                .sortOrder(c.getSortOrder())
                .children(buildTree(all, c.getId()))
                .build())
            .collect(Collectors.toList());
    }

    /** 分类树节点 VO。 */
    @lombok.Value
    @lombok.Builder(toBuilder = true)
    public static class MaterialCategoryTreeNode {
        Long id;
        String code;
        String name;
        Short sortOrder;
        List<MaterialCategoryTreeNode> children;
    }
}