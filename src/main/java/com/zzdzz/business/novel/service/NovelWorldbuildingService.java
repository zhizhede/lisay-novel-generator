package com.zzdzz.business.novel.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.zzdzz.business.novel.api.form.NovelWorldbuildingCreateFormReq;
import com.zzdzz.business.novel.api.form.NovelWorldbuildingUpdateFormReq;
import com.zzdzz.business.novel.api.vo.NovelWorldbuildingDetailVO;
import com.zzdzz.business.novel.api.vo.NovelWorldArtifactsVO;
import com.zzdzz.business.novel.api.vo.NovelWorldLocationVO;
import com.zzdzz.business.novel.api.vo.NovelWorldOrganizationsVO;
import com.zzdzz.business.novel.api.vo.NovelWorldPowerSystemVO;
import com.zzdzz.business.novel.api.vo.NovelWorldRacesVO;
import com.zzdzz.business.novel.api.vo.NovelWorldRulesVO;
import com.zzdzz.business.novel.api.vo.NovelWorldTimeVO;
import com.zzdzz.business.novel.persistence.entity.NovelWorldArtifactsDO;
import com.zzdzz.business.novel.persistence.entity.NovelWorldLocationDO;
import com.zzdzz.business.novel.persistence.entity.NovelWorldOrganizationsDO;
import com.zzdzz.business.novel.persistence.entity.NovelWorldPowerSystemDO;
import com.zzdzz.business.novel.persistence.entity.NovelWorldRacesDO;
import com.zzdzz.business.novel.persistence.entity.NovelWorldRulesDO;
import com.zzdzz.business.novel.persistence.entity.NovelWorldTimeDO;
import com.zzdzz.business.novel.persistence.entity.NovelWorldbuildingDO;
import com.zzdzz.business.novel.persistence.mapper.NovelWorldArtifactsMapper;
import com.zzdzz.business.novel.persistence.mapper.NovelWorldLocationMapper;
import com.zzdzz.business.novel.persistence.mapper.NovelWorldOrganizationsMapper;
import com.zzdzz.business.novel.persistence.mapper.NovelWorldPowerSystemMapper;
import com.zzdzz.business.novel.persistence.mapper.NovelWorldRacesMapper;
import com.zzdzz.business.novel.persistence.mapper.NovelWorldRulesMapper;
import com.zzdzz.business.novel.persistence.mapper.NovelWorldTimeMapper;
import com.zzdzz.business.novel.persistence.mapper.NovelWorldbuildingMapper;
import com.zzdzz.common.exception.BizException;
import com.zzdzz.common.result.ResultCode;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.stream.Collectors;

/**
 * 世界观 Service（业务侧 §3 ② · P4 D-3 7 维度子表聚合）。
 *
 * <p>聚合 1 总表 + 7 子表的 CRUD：
 * <ol>
 *   <li>{@code novel_worldbuilding} 总表</li>
 *   <li>{@code novel_world_time} 时间维度</li>
 *   <li>{@code novel_world_location} 地点维度</li>
 *   <li>{@code novel_world_rules} 规则维度</li>
 *   <li>{@code novel_world_organizations} 组织/势力</li>
 *   <li>{@code novel_world_power_system} 力量体系</li>
 *   <li>{@code novel_world_races} 种族</li>
 *   <li>{@code novel_world_artifacts} 重要物品</li>
 * </ol>
 *
 * <p>每个子表提供按 {@code worldbuildingId} 查询方法，用于章节生成时的 7 维度上下文组装。
 *
 * @author P4-novel-team
 */
@Service
@RequiredArgsConstructor
public class NovelWorldbuildingService {

    private final NovelWorldbuildingMapper worldbuildingMapper;
    private final NovelWorldTimeMapper worldTimeMapper;
    private final NovelWorldLocationMapper worldLocationMapper;
    private final NovelWorldRulesMapper worldRulesMapper;
    private final NovelWorldOrganizationsMapper worldOrganizationsMapper;
    private final NovelWorldPowerSystemMapper worldPowerSystemMapper;
    private final NovelWorldRacesMapper worldRacesMapper;
    private final NovelWorldArtifactsMapper worldArtifactsMapper;

    // ============ 总表 CRUD ============

    /**
     * 按项目获取世界观（取最新 status=1 已确认版）。
     */
    public NovelWorldbuildingDetailVO getByProject(Long projectId) {
        NovelWorldbuildingDO entity = worldbuildingMapper.selectOne(
            new LambdaQueryWrapper<NovelWorldbuildingDO>()
                .eq(NovelWorldbuildingDO::getProjectId, projectId)
                .eq(NovelWorldbuildingDO::getStatus, (short) 1)
                .orderByDesc(NovelWorldbuildingDO::getUpdateTime)
                .last("LIMIT 1"));
        if (entity == null) {
            // 退化到草稿
            entity = worldbuildingMapper.selectOne(
                new LambdaQueryWrapper<NovelWorldbuildingDO>()
                    .eq(NovelWorldbuildingDO::getProjectId, projectId)
                    .orderByDesc(NovelWorldbuildingDO::getUpdateTime)
                    .last("LIMIT 1"));
        }
        if (entity == null) {
            throw new BizException(ResultCode.NOVEL_WORLDVIEW_INCOMPLETE,
                "项目 " + projectId + " 尚未创建世界观");
        }
        return NovelWorldbuildingDetailVO.builder()
            .id(entity.getId())
            .projectId(entity.getProjectId())
            .summary(entity.getSummary())
            .versionTag(entity.getVersionTag())
            .status(entity.getStatus())
            .createdBy(entity.getCreatedBy())
            .updatedBy(entity.getUpdatedBy())
            .createTime(entity.getCreateTime())
            .updateTime(entity.getUpdateTime())
            .build();
    }

    @Transactional
    public Long create(NovelWorldbuildingCreateFormReq form) {
        NovelWorldbuildingDO entity = new NovelWorldbuildingDO();
        BeanUtils.copyProperties(form, entity);
        if (form.getProjectId() != null) { entity.setProjectId(Long.parseLong(form.getProjectId())); }
        entity.setId(null);
        if (entity.getStatus() == null) {
            entity.setStatus((short) 0);
        }
        worldbuildingMapper.insert(entity);
        return entity.getId();
    }

    @Transactional
    public void update(Long id, NovelWorldbuildingUpdateFormReq form) {
        NovelWorldbuildingDO entity = worldbuildingMapper.selectById(id);
        if (entity == null) {
            throw new BizException(ResultCode.NOVEL_WORLDVIEW_INCOMPLETE, "worldbuilding id=" + id + " 不存在");
        }
        BeanUtils.copyProperties(form, entity, "id");
        worldbuildingMapper.updateById(entity);
    }

    // ============ 7 子表 list（按 worldbuildingId）============

    public List<NovelWorldTimeVO> listTime(Long worldbuildingId) {
        return worldTimeMapper.selectList(
            new LambdaQueryWrapper<NovelWorldTimeDO>()
                .eq(NovelWorldTimeDO::getWorldbuildingId, worldbuildingId)
                .orderByAsc(NovelWorldTimeDO::getId))
            .stream().map(this::toTimeVO).collect(Collectors.toList());
    }

    public List<NovelWorldLocationVO> listLocation(Long worldbuildingId) {
        return worldLocationMapper.selectList(
            new LambdaQueryWrapper<NovelWorldLocationDO>()
                .eq(NovelWorldLocationDO::getWorldbuildingId, worldbuildingId)
                .orderByAsc(NovelWorldLocationDO::getId))
            .stream().map(this::toLocationVO).collect(Collectors.toList());
    }

    public List<NovelWorldRulesVO> listRules(Long worldbuildingId) {
        return worldRulesMapper.selectList(
            new LambdaQueryWrapper<NovelWorldRulesDO>()
                .eq(NovelWorldRulesDO::getWorldbuildingId, worldbuildingId)
                .orderByDesc(NovelWorldRulesDO::getPriority)
                .orderByAsc(NovelWorldRulesDO::getId))
            .stream().map(this::toRulesVO).collect(Collectors.toList());
    }

    public List<NovelWorldOrganizationsVO> listOrganizations(Long worldbuildingId) {
        return worldOrganizationsMapper.selectList(
            new LambdaQueryWrapper<NovelWorldOrganizationsDO>()
                .eq(NovelWorldOrganizationsDO::getWorldbuildingId, worldbuildingId)
                .orderByAsc(NovelWorldOrganizationsDO::getOrgName))
            .stream().map(this::toOrganizationsVO).collect(Collectors.toList());
    }

    public List<NovelWorldPowerSystemVO> listPowerSystem(Long worldbuildingId) {
        return worldPowerSystemMapper.selectList(
            new LambdaQueryWrapper<NovelWorldPowerSystemDO>()
                .eq(NovelWorldPowerSystemDO::getWorldbuildingId, worldbuildingId))
            .stream().map(this::toPowerSystemVO).collect(Collectors.toList());
    }

    public List<NovelWorldRacesVO> listRaces(Long worldbuildingId) {
        return worldRacesMapper.selectList(
            new LambdaQueryWrapper<NovelWorldRacesDO>()
                .eq(NovelWorldRacesDO::getWorldbuildingId, worldbuildingId))
            .stream().map(this::toRacesVO).collect(Collectors.toList());
    }

    public List<NovelWorldArtifactsVO> listArtifacts(Long worldbuildingId) {
        return worldArtifactsMapper.selectList(
            new LambdaQueryWrapper<NovelWorldArtifactsDO>()
                .eq(NovelWorldArtifactsDO::getWorldbuildingId, worldbuildingId))
            .stream().map(this::toArtifactsVO).collect(Collectors.toList());
    }

    // ============ VO 投影（所有 VO 都是 @Value 不可变，所以 BeanUtils 不能拷贝）============

    private NovelWorldTimeVO toTimeVO(NovelWorldTimeDO e) {
        return NovelWorldTimeVO.builder().id(e.getId()).projectId(e.getProjectId())
            .worldbuildingId(e.getWorldbuildingId()).eraName(e.getEraName())
            .startYear(e.getStartYear()).endYear(e.getEndYear())
            .keyEvents(e.getKeyEvents()).description(e.getDescription())
            .status(e.getStatus()).build();
    }

    private NovelWorldLocationVO toLocationVO(NovelWorldLocationDO e) {
        return NovelWorldLocationVO.builder().id(e.getId()).projectId(e.getProjectId())
            .worldbuildingId(e.getWorldbuildingId()).locationName(e.getLocationName())
            .locationType(e.getLocationType()).parentId(e.getParentId())
            .description(e.getDescription()).climate(e.getClimate())
            .population(e.getPopulation()).status(e.getStatus()).build();
    }

    private NovelWorldRulesVO toRulesVO(NovelWorldRulesDO e) {
        return NovelWorldRulesVO.builder().id(e.getId()).projectId(e.getProjectId())
            .worldbuildingId(e.getWorldbuildingId()).ruleCategory(e.getRuleCategory())
            .ruleTitle(e.getRuleTitle()).ruleContent(e.getRuleContent())
            .priority(e.getPriority()).status(e.getStatus()).build();
    }

    private NovelWorldOrganizationsVO toOrganizationsVO(NovelWorldOrganizationsDO e) {
        return NovelWorldOrganizationsVO.builder().id(e.getId()).projectId(e.getProjectId())
            .worldbuildingId(e.getWorldbuildingId()).orgName(e.getOrgName())
            .orgType(e.getOrgType()).leaderName(e.getLeaderName())
            .memberCount(e.getMemberCount()).alignment(e.getAlignment())
            .description(e.getDescription()).status(e.getStatus()).build();
    }

    private NovelWorldPowerSystemVO toPowerSystemVO(NovelWorldPowerSystemDO e) {
        return NovelWorldPowerSystemVO.builder().id(e.getId()).projectId(e.getProjectId())
            .worldbuildingId(e.getWorldbuildingId()).systemName(e.getSystemName())
            .tierDefinition(e.getTierDefinition()).sourceRule(e.getSourceRule())
            .restrictions(e.getRestrictions()).description(e.getDescription())
            .status(e.getStatus()).build();
    }

    private NovelWorldRacesVO toRacesVO(NovelWorldRacesDO e) {
        return NovelWorldRacesVO.builder().id(e.getId()).projectId(e.getProjectId())
            .worldbuildingId(e.getWorldbuildingId()).raceName(e.getRaceName())
            .traits(e.getTraits()).lifespan(e.getLifespan())
            .homeland(e.getHomeland()).description(e.getDescription())
            .status(e.getStatus()).build();
    }

    private NovelWorldArtifactsVO toArtifactsVO(NovelWorldArtifactsDO e) {
        return NovelWorldArtifactsVO.builder().id(e.getId()).projectId(e.getProjectId())
            .worldbuildingId(e.getWorldbuildingId()).artifactName(e.getArtifactName())
            .artifactType(e.getArtifactType()).powerLevel(e.getPowerLevel())
            .currentOwner(e.getCurrentOwner()).description(e.getDescription())
            .status(e.getStatus()).build();
    }
}