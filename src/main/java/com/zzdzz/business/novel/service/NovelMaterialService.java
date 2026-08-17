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
import com.zzdzz.business.novel.service.converter.NovelMaterialDetailConverter;
import com.zzdzz.business.novel.service.converter.NovelMaterialListConverter;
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
    private final NovelMaterialListConverter listConverter;       // A1 配套
    private final NovelMaterialDetailConverter detailConverter;   // A1 配套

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
            .map(listConverter::toVO).collect(Collectors.toList());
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
        MaterialDetailVO vo = detailConverter.toVO(entity);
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
        // Bug 3 修复：自动包装 JSONB 字段（payload / keywords）
        // 前端现在允许用户输入自然文本，后端统一封装为合法 JSON。
        // - payload：纯文本 → {"text":"..."}；已是 JSON 字符串则原样保留
        // - keywords：逗号分隔 → ["k1","k2",...]
        entity.setPayload(normalizePayload(form.getPayload()));
        entity.setKeywords(normalizeKeywords(form.getKeywords()));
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
        // Bug 3 修复：同步 JSON 包装
        if (form.getPayload() != null) {
            entity.setPayload(normalizePayload(form.getPayload()));
        }
        if (form.getKeywords() != null) {
            entity.setKeywords(normalizeKeywords(form.getKeywords()));
        }
        materialMapper.updateById(entity);

        if (form.getTagIds() != null) {
            // 重新绑定：先删后插
            tagRelationMapper.delete(new LambdaQueryWrapper<NovelMaterialTagRelationDO>()
                .eq(NovelMaterialTagRelationDO::getMaterialId, id));
            bindTags(id, form.getTagIds());
        }
    }

    /**
     * 把 payload 字段规范化为合法 JSON 字符串。
     * <p>输入已为合法 JSON 时直接保留；空 → {@code "{}"}；纯文本 → {@code {"text":"..."}}。
     */
    private String normalizePayload(String raw) {
        if (raw == null || raw.isBlank()) return "{}";
        String trimmed = raw.trim();
        if ((trimmed.startsWith("{") && trimmed.endsWith("}"))
                || (trimmed.startsWith("[") && trimmed.endsWith("]"))) {
            // 已是合法 JSON 形态，原样保留（这里依赖 MyBatis/PG JSONB 校验合法性）
            return raw;
        }
        return "{\"text\":" + escapeJsonString(raw) + "}";
    }

    /** 用最朴素的方式转义 JSON 字符串字面量（避免引入 Jackson 子包） */
    private String escapeJsonString(String s) {
        if (s == null) return "\"\"";
        StringBuilder sb = new StringBuilder(s.length() + 4);
        sb.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"':  sb.append("\\\""); break;
                case '\\': sb.append("\\\\"); break;
                case '\b': sb.append("\\b"); break;
                case '\f': sb.append("\\f"); break;
                case '\n': sb.append("\\n"); break;
                case '\r': sb.append("\\r"); break;
                case '\t': sb.append("\\t"); break;
                default:
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
            }
        }
        sb.append('"');
        return sb.toString();
    }

    /**
     * 把 keywords 字段规范化为合法 JSON 数组字符串。
     * <p>输入已为合法 JSON 数组时直接保留；逗号分隔 → JSON 数组；空 → {@code "[]"}。
     */
    private String normalizeKeywords(String raw) {
        if (raw == null || raw.isBlank()) return "[]";
        String trimmed = raw.trim();
        if (trimmed.startsWith("[") && trimmed.endsWith("]")) {
            return raw;
        }
        // 按中英文逗号 / 半角逗号切分
        String[] parts = trimmed.split("[,，;；]+");
        StringBuilder sb = new StringBuilder("[");
        boolean first = true;
        for (String p : parts) {
            String t = p.trim();
            if (t.isEmpty()) continue;
            if (!first) sb.append(',');
            sb.append('"').append(t.replace("\\", "\\\\").replace("\"", "\\\"")).append('"');
            first = false;
        }
        sb.append(']');
        return sb.toString();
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
     * 客户端按 id 查详情（带 created_by 强校验，A1 深修复）。
     */
    public MaterialDetailVO getByCreator(Long id) {
        NovelMaterialDO entity = materialMapper.selectById(id);
        ensureOwnedByCreator(entity, ResultCode.NOVEL_MATERIAL_NOT_FOUND,
            ResultCode.NOVEL_MATERIAL_ACCESS_DENIED, "素材");
        // tagIds 字段在 MaterialDetailVO 中暂未开放（A1 配套改造），仅返回基础 VO
        return detailConverter.toVO(entity);
    }

    /**
     * 客户端更新素材（带 created_by 强校验，A1 深修复）。
     */
    @Transactional
    public void updateByCreator(Long id, MaterialUpdateFormReq form) {
        NovelMaterialDO entity = materialMapper.selectById(id);
        ensureOwnedByCreator(entity, ResultCode.NOVEL_MATERIAL_NOT_FOUND,
            ResultCode.NOVEL_MATERIAL_ACCESS_DENIED, "素材");
        BeanUtils.copyProperties(form, entity, "id", "createdBy", "createTime");
        materialMapper.updateById(entity);
        bindTags(id, form.getTagIds());
    }

    /**
     * 客户端删除素材（带 created_by 强校验，A1 深修复）。
     */
    @Transactional
    public void deleteByCreator(Long id) {
        NovelMaterialDO entity = materialMapper.selectById(id);
        ensureOwnedByCreator(entity, ResultCode.NOVEL_MATERIAL_NOT_FOUND,
            ResultCode.NOVEL_MATERIAL_ACCESS_DENIED, "素材");
        tagRelationMapper.delete(new LambdaQueryWrapper<NovelMaterialTagRelationDO>()
            .eq(NovelMaterialTagRelationDO::getMaterialId, id));
        materialMapper.deleteById(id);
    }

    /**
     * 校验实体存在 + 软删除状态 + created_by == currentUserId。
     */
    private void ensureOwnedByCreator(NovelMaterialDO entity, ResultCode notFound,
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
    public PageResp<MaterialListVO> listByCreator(Long current, Long size) {
        Long userId = com.zzdzz.common.context.UserContext.getUserId();
        if (userId == null) {
            throw new BizException(ResultCode.AI_INPUT_EMPTY, "未登录或 token 无效");
        }
        Page<NovelMaterialDO> page = new Page<>(current, size);
        LambdaQueryWrapper<NovelMaterialDO> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(NovelMaterialDO::getCreatedBy, userId);
        wrapper.orderByDesc(NovelMaterialDO::getUpdateTime);
        IPage<NovelMaterialDO> result = materialMapper.selectPage(page, wrapper);
        List<MaterialListVO> records = listConverter.toListVO(result.getRecords());
        return PageResp.<MaterialListVO>builder()
            .records(records)
            .total(result.getTotal())
            .current(current)
            .size(size)
            .build();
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

    }