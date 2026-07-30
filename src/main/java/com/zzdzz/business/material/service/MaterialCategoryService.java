package com.zzdzz.business.material.service;

import com.zzdzz.business.material.api.form.MaterialCategoryCreateFormReq;
import com.zzdzz.business.material.api.vo.MaterialCategoryVO;
import com.zzdzz.business.material.entity.MaterialCategoryDO;
import com.zzdzz.business.material.mapper.MaterialCategoryMapper;
import com.zzdzz.common.exception.BizException;
import com.zzdzz.common.result.ResultCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * 素材分类 Service。
 *
 * <p>规范：Service 不感知 HTTP（不返回 Result），失败抛 BizException，成功返回 VO。
 *
 * <p>V1 实现：
 * <ul>
 *   <li>create - 基础创建（继承 BaseAuditEntity 自动填充 6 字段）</li>
 *   <li>listAll - 列出当前可见的所有分类（按 parent_id 排序）</li>
 *   <li>getById - 按 id 查询</li>
 *   <li>listByParent - 按 parent_id 查询子分类</li>
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MaterialCategoryService {

    private final MaterialCategoryMapper mapper;

    /**
     * 创建素材分类。
     *
     * @throws BizException 4110 同 code 已存在
     */
    @Transactional
    public MaterialCategoryVO create(MaterialCategoryCreateFormReq req) {
        // 业务校验：code 不能与现有分类冲突（DB partial unique 会兜底，这里给业务级错误码）
        long existing = mapper.selectCount(
            new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<MaterialCategoryDO>()
                .eq(MaterialCategoryDO::getCode, req.getCode())
                .eq(MaterialCategoryDO::getDeleted, (short) 0)
        );
        if (existing > 0) {
            throw new BizException(ResultCode.AI_MODEL_DUPLICATE_CODE,
                "Category code 已存在: " + req.getCode());
        }

        MaterialCategoryDO d = new MaterialCategoryDO();
        d.setCode(req.getCode());
        d.setName(req.getName());
        d.setParentId(req.getParentId());
        d.setSortOrder(req.getSortOrder() == null ? 0 : req.getSortOrder());
        d.setIcon(req.getIcon());
        d.setDescription(req.getDescription());
        // scope_type/owner_user_id 由调用方/Service 根据登录态决定（V1 简化 - 全用 GLOBAL）
        d.setScopeType((short) 0);
        d.setOwnerUserId(null);

        mapper.insert(d);
        log.info("[MaterialCategory] created id={} code={}", d.getId(), d.getCode());
        return toVO(d);
    }

    /** 按 id 查询（不存在抛 BizException 2001） */
    public MaterialCategoryVO getById(Long id) {
        MaterialCategoryDO d = mapper.selectById(id);
        if (d == null || d.getDeleted() != 0) {
            throw new BizException(ResultCode.DATA_NOT_FOUND, "MaterialCategory not found: " + id);
        }
        return toVO(d);
    }

    /** 列出所有未删除分类（按 parent_id, sort_order 排序） */
    public List<MaterialCategoryVO> listAll() {
        List<MaterialCategoryDO> list = mapper.selectList(
            new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<MaterialCategoryDO>()
                .eq(MaterialCategoryDO::getDeleted, (short) 0)
                .orderByAsc(MaterialCategoryDO::getParentId, MaterialCategoryDO::getSortOrder, MaterialCategoryDO::getId)
        );
        return list.stream().map(this::toVO).toList();
    }

    /** 按 parent_id 列出子分类（parentId=null 查根分类） */
    public List<MaterialCategoryVO> listByParent(Long parentId) {
        List<MaterialCategoryDO> list;
        if (parentId == null) {
            list = mapper.selectList(
                new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<MaterialCategoryDO>()
                    .isNull(MaterialCategoryDO::getParentId)
                    .eq(MaterialCategoryDO::getDeleted, (short) 0)
                    .orderByAsc(MaterialCategoryDO::getSortOrder, MaterialCategoryDO::getId)
            );
        } else {
            list = mapper.selectList(
                new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<MaterialCategoryDO>()
                    .eq(MaterialCategoryDO::getParentId, parentId)
                    .eq(MaterialCategoryDO::getDeleted, (short) 0)
                    .orderByAsc(MaterialCategoryDO::getSortOrder, MaterialCategoryDO::getId)
            );
        }
        return list.stream().map(this::toVO).toList();
    }

    private MaterialCategoryVO toVO(MaterialCategoryDO d) {
        return MaterialCategoryVO.builder()
            .id(d.getId())
            .code(d.getCode())
            .name(d.getName())
            .parentId(d.getParentId())
            .sortOrder(d.getSortOrder())
            .icon(d.getIcon())
            .description(d.getDescription())
            .scopeType(d.getScopeType())
            .ownerUserId(d.getOwnerUserId())
            .version(d.getVersion())
            .createTime(d.getCreateTime() == null ? null : d.getCreateTime().toString())
            .updateTime(d.getUpdateTime() == null ? null : d.getUpdateTime().toString())
            .build();
    }
}
