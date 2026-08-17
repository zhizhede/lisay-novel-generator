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
import com.zzdzz.business.novel.audit.AuditEvent;
import com.zzdzz.business.novel.audit.EntityType;
import com.zzdzz.business.novel.common.CharacterProfileValidator;
import com.zzdzz.business.novel.common.NovelConstants;
import com.zzdzz.business.novel.persistence.entity.NovelCharacterDO;
import com.zzdzz.business.novel.persistence.mapper.NovelCharacterMapper;
import com.zzdzz.business.novel.persistence.mapper.NovelProjectMapper;
import com.zzdzz.business.novel.service.converter.NovelCharacterDetailConverter;
import com.zzdzz.business.novel.service.converter.NovelCharacterListConverter;
import com.zzdzz.common.api.vo.PageResp;
import com.zzdzz.common.context.UserContext;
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
    private final NovelProjectMapper projectMapper;
    private final NovelCharacterListConverter listConverter;       // A1 配套（P4 §3.6 修复）
    private final NovelCharacterDetailConverter detailConverter;   // A1 配套（P4 §3.6 修复）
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
                // @Value 不可变 VO 改造：用 toBuilder() 创建新实例（§3.6 强约束）
                vo = vo.toBuilder().profile(profile).build();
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
    @AuditEvent(
        eventType = NovelConstants.EVENT_CHARACTER_CREATED,
        entityType = EntityType.NOVEL_CHARACTER,
        entityIdSpel = "#result",
        projectIdSpel = "#form.projectId",
        remark = "'创建角色: ' + #form.name"
    )
    public Long create(NovelCharacterCreateFormReq form) {
        // FK 完整性校验：projectId 必须指向已存在的、未软删的 project
        // (对照 NovelOutlineService.create() 实现,  原 CharacterService 缺失此校验会导致孤儿行)
        if (form.getProjectId() != null
                && projectMapper.selectById(form.getProjectId()) == null) {
            throw new BizException(ResultCode.NOVEL_PROJECT_NOT_FOUND,
                    "projectId=" + form.getProjectId() + " not found");
        }
        NovelCharacterDO entity = new NovelCharacterDO();
        BeanUtils.copyProperties(form, entity);
        if (form.getProjectId() != null) { entity.setProjectId(form.getProjectId()); }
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
    @AuditEvent(
        eventType = NovelConstants.EVENT_CHARACTER_UPDATED,
        entityType = EntityType.NOVEL_CHARACTER,
        entityIdSpel = "#id",
        projectIdSpel = "#entity.projectId",
        remark = "'更新角色 id=' + #id"
    )
    public void update(Long id, NovelCharacterUpdateFormReq form) {
        NovelCharacterDO entity = characterMapper.selectById(id);
        if (entity == null) {
            throw new BizException(ResultCode.NOVEL_CHARACTER_NOT_FOUND);
        }
        // FK 完整性校验：DB 中 entity.projectId 必须指向已存在的 project
        if (entity.getProjectId() != null
                && projectMapper.selectById(entity.getProjectId()) == null) {
            throw new BizException(ResultCode.NOVEL_PROJECT_NOT_FOUND,
                    "orphan character id=" + id + " projectId=" + entity.getProjectId() + " missing");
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
    @AuditEvent(
        eventType = NovelConstants.EVENT_CHARACTER_DELETED,
        entityType = EntityType.NOVEL_CHARACTER,
        entityIdSpel = "#id",
        projectIdSpel = "#entity.projectId",
        remark = "'软删除角色 id=' + #id"
    )
    public void delete(Long id) {
        NovelCharacterDO entity = characterMapper.selectById(id);
        if (entity == null) {
            throw new BizException(ResultCode.NOVEL_CHARACTER_NOT_FOUND);
        }
        characterMapper.deleteById(id);
    }

    /**
     * 客户端按 id 查详情（带 created_by 强校验，A1 深修复）。
     */
    public NovelCharacterDetailVO getByCreator(Long id) {
        NovelCharacterDO entity = characterMapper.selectById(id);
        ensureOwnedByCreator(entity, ResultCode.NOVEL_CHARACTER_NOT_FOUND,
            ResultCode.NOVEL_CHARACTER_ACCESS_DENIED, "角色");
        NovelCharacterDetailVO vo = detailConverter.toVO(entity);
        // 4 层结构反序列化（@Value 不可变用 toBuilder）
        if (entity.getCharacterProfile() != null && !entity.getCharacterProfile().isBlank()) {
            try {
                CharacterProfile profile = objectMapper.readValue(entity.getCharacterProfile(), CharacterProfile.class);
                vo = vo.toBuilder().profile(profile).build();
            } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
                log.warn("Character profile JSON 反序列化失败 id={}, err={}", id, e.getMessage());
            }
        }
        return vo;
    }

    /**
     * 客户端更新角色（带 created_by 强校验，A1 深修复）。
     */
    @Transactional
    public void updateByCreator(Long id, NovelCharacterUpdateFormReq form) {
        NovelCharacterDO entity = characterMapper.selectById(id);
        ensureOwnedByCreator(entity, ResultCode.NOVEL_CHARACTER_NOT_FOUND,
            ResultCode.NOVEL_CHARACTER_ACCESS_DENIED, "角色");
        BeanUtils.copyProperties(form, entity, "id", "createdBy");
        if (form.getProfile() != null) {
            entity.setCharacterProfile(toJson(form.getProfile()));
        }
        characterMapper.updateById(entity);
    }

    /**
     * 客户端删除角色（带 created_by 强校验，A1 深修复）。
     */
    @Transactional
    public void deleteByCreator(Long id) {
        NovelCharacterDO entity = characterMapper.selectById(id);
        ensureOwnedByCreator(entity, ResultCode.NOVEL_CHARACTER_NOT_FOUND,
            ResultCode.NOVEL_CHARACTER_ACCESS_DENIED, "角色");
        characterMapper.deleteById(id);
    }

    /**
     * 校验实体存在 + 软删除状态 + created_by == currentUserId。
     */
    private void ensureOwnedByCreator(NovelCharacterDO entity, ResultCode notFound,
                                       ResultCode accessDenied, String entityName) {
        if (entity == null || entity.getDeleted() != null && entity.getDeleted() != 0) {
            throw new BizException(notFound, entityName + "不存在或已删除");
        }
        Long userId = UserContext.getUserId();
        // createdBy 是 Long(userId)，必须 Long.equals(Long)；String.equals(Long) 恒 false 会误杀本人
        if (userId == null || !userId.equals(entity.getCreatedBy())) {
            throw new BizException(accessDenied, "无权操作他人的" + entityName);
        }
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
        // A1 配套：DO → VO 投影走 Converter（§3.6 强约束 + §3.2.4 红线）
        return listConverter.toVO(entity);
    }

    private NovelCharacterDetailVO toDetailVO(NovelCharacterDO entity) {
        // A1 配套：DO → VO 投影走 Converter（§3.6 强约束 + §3.2.4 红线）
        return detailConverter.toVO(entity);
    }

    private String toJson(CharacterProfile profile) {
        try {
            return objectMapper.writeValueAsString(profile);
        } catch (JsonProcessingException e) {
            throw new BizException(ResultCode.NOVEL_CHARACTER_PROFILE_INVALID,
                "4 层结构 JSON 序列化失败: " + e.getMessage());
        }
    }

    /**
     * 客户端分页列表（按 created_by 强校验，A1 配套）。
     */
    public PageResp<NovelCharacterListVO> listByCreator(Long current, Long size) {
        Long userId = UserContext.getUserId();
        if (userId == null) {
            throw new BizException(ResultCode.AI_INPUT_EMPTY, "未登录或 token 无效");
        }
        Page<NovelCharacterDO> page = new Page<>(current, size);
        LambdaQueryWrapper<NovelCharacterDO> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(NovelCharacterDO::getCreatedBy, userId);
        wrapper.orderByDesc(NovelCharacterDO::getUpdateTime);
        IPage<NovelCharacterDO> result = characterMapper.selectPage(page, wrapper);
        List<NovelCharacterListVO> records = listConverter.toListVO(result.getRecords());
        return PageResp.<NovelCharacterListVO>builder()
            .records(records)
            .total(result.getTotal())
            .current(current)
            .size(size)
            .build();
    }
}