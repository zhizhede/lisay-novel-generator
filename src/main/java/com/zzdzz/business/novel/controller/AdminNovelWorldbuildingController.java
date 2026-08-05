package com.zzdzz.business.novel.controller;

import com.zzdzz.business.novel.api.form.NovelWorldbuildingCreateFormReq;
import com.zzdzz.business.novel.api.form.NovelWorldbuildingUpdateFormReq;
import com.zzdzz.business.novel.api.vo.NovelWorldArtifactsVO;
import com.zzdzz.business.novel.api.vo.NovelWorldLocationVO;
import com.zzdzz.business.novel.api.vo.NovelWorldOrganizationsVO;
import com.zzdzz.business.novel.api.vo.NovelWorldPowerSystemVO;
import com.zzdzz.business.novel.api.vo.NovelWorldRacesVO;
import com.zzdzz.business.novel.api.vo.NovelWorldRulesVO;
import com.zzdzz.business.novel.api.vo.NovelWorldTimeVO;
import com.zzdzz.business.novel.api.vo.NovelWorldbuildingDetailVO;
import com.zzdzz.business.novel.service.NovelWorldbuildingService;
import com.zzdzz.common.result.Result;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * Admin 端世界观 Controller（业务侧 §3 ② · P4 D-3 7 维度子表聚合）。
 *
 * <p>端点：
 * <ul>
 *   <li>GET /api/admin/novel/worldbuilding/by-project/{projectId} 总表详情</li>
 *   <li>POST /api/admin/novel/worldbuilding/create 创建</li>
 *   <li>PUT /api/admin/novel/worldbuilding/{id} 更新</li>
 *   <li>GET /api/admin/novel/worldbuilding/{worldbuildingId}/time 时间维度</li>
 *   <li>GET /api/admin/novel/worldbuilding/{worldbuildingId}/location 地点维度</li>
 *   <li>GET /api/admin/novel/worldbuilding/{worldbuildingId}/rules 规则维度</li>
 *   <li>GET /api/admin/novel/worldbuilding/{worldbuildingId}/organizations 组织维度</li>
 *   <li>GET /api/admin/novel/worldbuilding/{worldbuildingId}/power-system 力量体系</li>
 *   <li>GET /api/admin/novel/worldbuilding/{worldbuildingId}/races 种族</li>
 *   <li>GET /api/admin/novel/worldbuilding/{worldbuildingId}/artifacts 重要物品</li>
 * </ul>
 *
 * @author P4-novel-team
 */
@RestController
@RequestMapping("/api/admin/novel/worldbuilding")
@RequiredArgsConstructor
public class AdminNovelWorldbuildingController {

    private final NovelWorldbuildingService worldbuildingService;

    @GetMapping("/by-project/{projectId}")
    public Result<NovelWorldbuildingDetailVO> getByProject(@PathVariable Long projectId) {
        return Result.success(worldbuildingService.getByProject(projectId));
    }

    @PostMapping("/create")
    public Result<Long> create(@Valid @RequestBody NovelWorldbuildingCreateFormReq form) {
        return Result.success(worldbuildingService.create(form));
    }

    @PutMapping("/{id}")
    public Result<Void> update(@PathVariable Long id, @Valid @RequestBody NovelWorldbuildingUpdateFormReq form) {
        worldbuildingService.update(id, form);
        return Result.success();
    }

    @GetMapping("/{worldbuildingId}/time")
    public Result<List<NovelWorldTimeVO>> listTime(@PathVariable Long worldbuildingId) {
        return Result.success(worldbuildingService.listTime(worldbuildingId));
    }

    @GetMapping("/{worldbuildingId}/location")
    public Result<List<NovelWorldLocationVO>> listLocation(@PathVariable Long worldbuildingId) {
        return Result.success(worldbuildingService.listLocation(worldbuildingId));
    }

    @GetMapping("/{worldbuildingId}/rules")
    public Result<List<NovelWorldRulesVO>> listRules(@PathVariable Long worldbuildingId) {
        return Result.success(worldbuildingService.listRules(worldbuildingId));
    }

    @GetMapping("/{worldbuildingId}/organizations")
    public Result<List<NovelWorldOrganizationsVO>> listOrganizations(@PathVariable Long worldbuildingId) {
        return Result.success(worldbuildingService.listOrganizations(worldbuildingId));
    }

    @GetMapping("/{worldbuildingId}/power-system")
    public Result<List<NovelWorldPowerSystemVO>> listPowerSystem(@PathVariable Long worldbuildingId) {
        return Result.success(worldbuildingService.listPowerSystem(worldbuildingId));
    }

    @GetMapping("/{worldbuildingId}/races")
    public Result<List<NovelWorldRacesVO>> listRaces(@PathVariable Long worldbuildingId) {
        return Result.success(worldbuildingService.listRaces(worldbuildingId));
    }

    @GetMapping("/{worldbuildingId}/artifacts")
    public Result<List<NovelWorldArtifactsVO>> listArtifacts(@PathVariable Long worldbuildingId) {
        return Result.success(worldbuildingService.listArtifacts(worldbuildingId));
    }
}