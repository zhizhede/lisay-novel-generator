package com.zzdzz.business.novel.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zzdzz.business.novel.api.dto.CharacterProfile;
import com.zzdzz.business.novel.api.dto.NovelCharacterQueryDTO;
import com.zzdzz.business.novel.api.form.NovelCharacterCreateFormReq;
import com.zzdzz.business.novel.api.form.NovelCharacterUpdateFormReq;
import com.zzdzz.business.novel.api.vo.NovelCharacterDetailVO;
import com.zzdzz.business.novel.api.vo.NovelCharacterListVO;
import com.zzdzz.business.novel.common.CharacterProfileValidator;
import com.zzdzz.business.novel.persistence.entity.NovelCharacterDO;
import com.zzdzz.business.novel.persistence.mapper.NovelCharacterMapper;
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
 * 角色 Service（业务侧 §3 ③ · P4 4 层结构化）。
 *
 * <p>P4 增强：4 层人设结构编解码（CharacterProfile ↔ JSONB 字符串）
 * + 写入前调用 {@link CharacterProfileValidator} 硬校验（修复 T-2 写作禁令 5-6 条）。
 *
 * <p>兼容 AdminNovelCharacterController 接口（{@code list(NovelCharacterQueryDTO)}）。
 *
 * @author P4-novel-team
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class NovelCharacterService {

    private final NovelCharacterMapper characterMapper;
    private final ObjectMapper objectMapper;

    /**
     * 分页列表查询（兼容 AdminNovelCharacterController）。
     */
    public PageResp<NovelCharacterListVO> list(NovelCharacterQueryDTO query) {
        Long current = query.getCurrent() == null ? 1L : query.getCurrent();
        Long size = query.getSize() == null ? 20L : query.getSize();
        Page<NovelCharacterDO> page = new Page<>(current, size);
        LambdaQueryWrapper<NovelCharacterDO> wrapper = new LambdaQueryWrapper<>();
        if (query.getProjectId() != null) {
            wrapper.eq(NovelCharacterDO::getProjectId, query.getProjectId());
        }
        if (query.getCharacterType() != null) {
            wrapper.eq(NovelCharacterDO::getCharacterType, query.getCharacterType());
        }
        if (query.getStatus() != null) {
            wrapper.eq(NovelCharacterDO::getStatus, query.getStatus());
        }
        if (query.getKeyword() != null && !query.getKeyword().isBlank()) {
            wrapper.like(NovelCharacterDO::getName, query.getKeyword());
        }
        wrapper.orderByAsc(NovelCharacterDO::getCharacterType)
                .orderByDesc(NovelCharacterDO::getUpdateTime);
        IPage<NovelCharacterDO> result = characterMapper.selectPage(page, wrapper);
        List<NovelCharacterListVO> records = result.getRecords().stream()
            .map(this::toListVO)
            .collect(Collectors.toList());
        return PageResp.<NovelCharacterListVO>builder()
            .records(records)
            .total(result.getTotal())
            .current(current)
            .size(size)
            .build();
    }

    /**
     * 详情查询（含 4 层结构 CharacterProfile 反序列化）。
     */
    public NovelCharacterDetailVO get(Long id) {
        NovelCharacterDO entity = characterMapper.selectById(id);
        if (entity == null) {
            throw new BizException(ResultCode.NOVEL_CHARACTER_NOT_FOUND);
        }
        NovelCharacterDetailVO vo = toDetailVO(entity);
        if (entity.getCharacterProfile() != null && !entity.getCharacterProfile().isBlank()) {
            try {
                CharacterProfile profile = objectMapper.readValue(entity.getCharacterProfile(), CharacterProfile.class);
                vo.setProfile(profile);
            } catch (JsonProcessingException e) {
                log.warn("Character profile JSON 反序列化失败 id={}, err={}", id, e.getMessage());
            }
        }
        return vo;
    }

    /**
     * 创建角色（含 4 层结构校验）。
     */
    @Transactional
    public Long create(NovelCharacterCreateFormReq form) {
        NovelCharacterDO entity = new NovelCharacterDO();
        BeanUtils.copyProperties(form, entity);
        if (form.getProjectId() != null) { entity.setProjectId(Long.parseLong(form.getProjectId())); }
        entity.setId(null);
        if (entity.getStatus() == null) {
            entity.setStatus((short) 0);
        }
        // P4 4 层结构校验与序列化
        if (form.getProfile() != null) {
            CharacterProfileValidator.validate(form.getProfile());
            entity.setCharacterProfile(toJson(form.getProfile()));
        }
        characterMapper.insert(entity);
        return entity.getId();
    }

    /**
     * 更新角色（含 4 层结构校验）。
     */
    @Transactional
    public void update(Long id, NovelCharacterUpdateFormReq form) {
        NovelCharacterDO entity = characterMapper.selectById(id);
        if (entity == null) {
            throw new BizException(ResultCode.NOVEL_CHARACTER_NOT_FOUND);
        }
        BeanUtils.copyProperties(form, entity, "id");
        if (form.getProfile() != null) {
            CharacterProfileValidator.validate(form.getProfile());
            entity.setCharacterProfile(toJson(form.getProfile()));
        }
        characterMapper.updateById(entity);
    }

    /**
     * 删除角色（软删除）。
     */
    @Transactional
    public void delete(Long id) {
        NovelCharacterDO entity = characterMapper.selectById(id);
        if (entity == null) {
            throw new BizException(ResultCode.NOVEL_CHARACTER_NOT_FOUND);
        }
        characterMapper.deleteById(id);
    }

    /**
     * 按项目查询所有角色（用于章节生成的上下文组装）。
     */
    public List<NovelCharacterListVO> listByProject(Long projectId) {
        List<NovelCharacterDO> list = characterMapper.selectList(
            new LambdaQueryWrapper<NovelCharacterDO>()
                .eq(NovelCharacterDO::getProjectId, projectId)
                .orderByAsc(NovelCharacterDO::getCharacterType)
                .orderByDesc(NovelCharacterDO::getUpdateTime));
        return list.stream().map(this::toListVO).collect(Collectors.toList());
    }

    private NovelCharacterListVO toListVO(NovelCharacterDO entity) {
        NovelCharacterListVO vo = new NovelCharacterListVO();
        BeanUtils.copyProperties(entity, vo);
        return vo;
    }

    private NovelCharacterDetailVO toDetailVO(NovelCharacterDO entity) {
        NovelCharacterDetailVO vo = new NovelCharacterDetailVO();
        BeanUtils.copyProperties(entity, vo);
        return vo;
    }

    private String toJson(CharacterProfile profile) {
        try {
            return objectMapper.writeValueAsString(profile);
        } catch (JsonProcessingException e) {
            throw new BizException(ResultCode.NOVEL_CHARACTER_PROFILE_INVALID,
                "4 层结构 JSON 序列化失败: " + e.getMessage());
        }
    }
}