package com.zzdzz.business.novel.controller;

import com.zzdzz.business.novel.api.form.MaterialRelationAttachFormReq;
import com.zzdzz.business.novel.api.vo.MaterialRelationDetailVO;
import com.zzdzz.business.novel.common.NovelConstants;
import com.zzdzz.business.novel.persistence.entity.MaterialRelationDO;
import com.zzdzz.business.novel.persistence.entity.NovelChapterDO;
import com.zzdzz.business.novel.persistence.entity.NovelChapterOutlineDO;
import com.zzdzz.business.novel.persistence.entity.NovelMaterialDO;
import com.zzdzz.business.novel.persistence.mapper.MaterialRelationMapper;
import com.zzdzz.business.novel.persistence.mapper.NovelChapterMapper;
import com.zzdzz.business.novel.persistence.mapper.NovelChapterOutlineMapper;
import com.zzdzz.business.novel.service.MaterialRelationService;
import com.zzdzz.common.exception.BizException;
import com.zzdzz.common.result.Result;
import com.zzdzz.common.result.ResultCode;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 素材关联 Controller（小说"接力式"生成链路 · P0 业务侧 · admin 域）。
 *
 * <p>端点：
 * <ul>
 *   <li>GET /api/admin/novel/material-relation/list?targetType=&targetId=&inheritance= 挂载列表（含继承链可选）</li>
 *   <li>GET /api/admin/novel/material-relation/list-by-material?materialId= 素材被哪些 target 引用</li>
 *   <li>POST /api/admin/novel/material-relation/attach 手动挂载</li>
 *   <li>DELETE /api/admin/novel/material-relation/{relationId} 解挂</li>
 *   <li>GET /api/admin/novel/material-relation/{relationId} 单条详情</li>
 * </ul>
 *
 * <p>权限码：novel:material-relation:list / .attach / .detach / .view（init-203）。
 *
 * @author novel-generator
 * @since P5 P0 (2026-08-12)
 */
@RestController
@RequestMapping("/api/admin/novel/material-relation")
@RequiredArgsConstructor
public class AdminMaterialRelationController {

    private final MaterialRelationService relationService;
    private final MaterialRelationMapper relationMapper;
    private final NovelChapterMapper chapterMapper;
    private final NovelChapterOutlineMapper chapterOutlineMapper;

    /**
     * 列出某 target 的挂载关系（含/不含继承链）。
     *
     * @param targetType   目标类型（OUTLINE / CHAPTER_OUTLINE / CHAPTER / VOLUME）
     * @param targetId     目标 id
     * @param inheritance  是否沿继承链查询（仅 CHAPTER 有效，自动展开 chapterOutline → outline）
     */
    @GetMapping("/list")
    public Result<List<MaterialRelationDetailVO>> listByTarget(
        @RequestParam String targetType,
        @RequestParam Long targetId,
        @RequestParam(required = false, defaultValue = "false") Boolean inheritance) {

        List<MaterialRelationDO> relations;
        List<NovelMaterialDO> materials;

        if (Boolean.TRUE.equals(inheritance) && NovelConstants.TARGET_TYPE_CHAPTER.equals(targetType)) {
            // 章节专用：沿继承链查询
            materials = relationService.listForChapterWithInheritance(targetId);
            relations = listInheritedRelations(targetId);
        } else {
            // 标准查询：仅直接挂载
            relations = relationService.listRelationsByTarget(targetType, targetId);
            materials = relationService.listByTarget(targetType, targetId);
        }

        Map<Long, NovelMaterialDO> materialById = materials.stream()
            .collect(Collectors.toMap(NovelMaterialDO::getId, m -> m, (a, b) -> a, HashMap::new));

        List<MaterialRelationDetailVO> result = relations.stream()
            .map(r -> toDetailVO(r, materialById.get(r.getMaterialId())))
            .collect(Collectors.toList());
        return Result.success(result);
    }

    /**
     * 列出某素材被哪些 target 引用。
     */
    @GetMapping("/list-by-material")
    public Result<List<MaterialRelationDetailVO>> listByMaterial(@RequestParam Long materialId) {
        List<MaterialRelationDO> relations = relationService.listByMaterial(materialId);
        List<MaterialRelationDetailVO> result = relations.stream()
            .map(r -> toDetailVO(r, null))
            .collect(Collectors.toList());
        return Result.success(result);
    }

    /**
     * 单条挂载详情。
     */
    @GetMapping("/{relationId}")
    public Result<MaterialRelationDetailVO> getDetail(@PathVariable Long relationId) {
        MaterialRelationDO r = relationMapper.selectById(relationId);
        if (r == null) {
            return Result.success(null);
        }
        NovelMaterialDO material = relationService.listMaterialsByIds(List.of(r.getMaterialId()))
            .stream().findFirst().orElse(null);
        return Result.success(toDetailVO(r, material));
    }

    /**
     * 手动挂载素材到目标。
     */
    @PostMapping("/attach")
    public Result<Long> attach(@Valid @RequestBody MaterialRelationAttachFormReq form) {
        Long relationId = relationService.attach(
            form.getMaterialId(),
            form.getTargetType(),
            form.getTargetId(),
            form.getRole());
        return Result.success(relationId);
    }

    /**
     * 解挂素材关联。
     */
    @DeleteMapping("/{relationId}")
    public Result<Void> detach(@PathVariable Long relationId) {
        relationService.detach(relationId);
        return Result.success();
    }

    // ============================================================
    // 内部方法
    // ============================================================

    /**
     * 拉章节的继承链挂载关系（细纲继承 + 大纲继承）。
     */
    private List<MaterialRelationDO> listInheritedRelations(Long chapterId) {
        NovelChapterDO chapter = chapterMapper.selectById(chapterId);
        if (chapter == null || chapter.getChapterOutlineId() == null) return List.of();

        List<MaterialRelationDO> fromChapterOutline = relationService.listRelationsByTarget(
            NovelConstants.TARGET_TYPE_CHAPTER_OUTLINE, chapter.getChapterOutlineId());

        NovelChapterOutlineDO chapterOutline = chapterOutlineMapper.selectById(chapter.getChapterOutlineId());
        if (chapterOutline == null || chapterOutline.getOutlineId() == null) {
            return fromChapterOutline;
        }
        List<MaterialRelationDO> fromOutline = relationService.listRelationsByTarget(
            NovelConstants.TARGET_TYPE_OUTLINE, chapterOutline.getOutlineId());

        return mergeUniqueRelations(fromChapterOutline, fromOutline);
    }

    /**
     * 合并两批挂载关系，按 relationId 去重保序。
     */
    private List<MaterialRelationDO> mergeUniqueRelations(List<MaterialRelationDO> a, List<MaterialRelationDO> b) {
        LinkedHashMap<Long, MaterialRelationDO> map = new LinkedHashMap<>();
        if (a != null) {
            for (MaterialRelationDO r : a) {
                if (r != null && r.getId() != null) map.put(r.getId(), r);
            }
        }
        if (b != null) {
            for (MaterialRelationDO r : b) {
                if (r != null && r.getId() != null && !map.containsKey(r.getId())) {
                    map.put(r.getId(), r);
                }
            }
        }
        return new ArrayList<>(map.values());
    }

    /**
     * MaterialRelationDO + NovelMaterialDO → DetailVO。
     */
    private MaterialRelationDetailVO toDetailVO(MaterialRelationDO r, NovelMaterialDO m) {
        if (r == null) return null;
        return MaterialRelationDetailVO.builder()
            .relationId(r.getId())
            .materialId(r.getMaterialId())
            .materialTitle(m == null ? null : m.getTitle())
            .materialType(m == null ? null : m.getType())
            .targetType(r.getTargetType())
            .targetId(r.getTargetId())
            .role(r.getRole())
            .sourceType(r.getSourceType())
            .sortOrder(r.getSortOrder())
            .createTime(r.getCreateTime())
            .createdBy(r.getCreatedBy() == null ? null : String.valueOf(r.getCreatedBy()))
            .build();
    }
}