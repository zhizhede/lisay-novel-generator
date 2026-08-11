package com.zzdzz.business.novel.service;

import com.zzdzz.business.novel.audit.AuditEvent;
import com.zzdzz.business.novel.audit.EntityType;
import com.zzdzz.business.novel.common.NovelConstants;
import com.zzdzz.business.novel.persistence.entity.MaterialRelationDO;
import com.zzdzz.business.novel.persistence.entity.NovelChapterDO;
import com.zzdzz.business.novel.persistence.entity.NovelChapterOutlineDO;
import com.zzdzz.business.novel.persistence.entity.NovelMaterialDO;
import com.zzdzz.business.novel.persistence.entity.NovelOutlineDO;
import com.zzdzz.business.novel.persistence.mapper.MaterialRelationMapper;
import com.zzdzz.business.novel.persistence.mapper.NovelChapterMapper;
import com.zzdzz.business.novel.persistence.mapper.NovelChapterOutlineMapper;
import com.zzdzz.business.novel.persistence.mapper.NovelMaterialMapper;
import com.zzdzz.business.novel.persistence.mapper.NovelOutlineMapper;
import com.zzdzz.common.exception.BizException;
import com.zzdzz.common.result.ResultCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 素材关联 Service（小说"接力式"生成链路 · P0 业务侧）。
 *
 * <p>详见 init-202-material-relation-tables.sql。
 *
 * <p><b>核心职责</b>：
 * <ul>
 *   <li>生成完成时自动挂载全部素材（{@link #attachAllByProject}）</li>
 *   <li>用户手动挂载（{@link #attach}）</li>
 *   <li>用户手动解挂（{@link #detach}）</li>
 *   <li>查询挂载关系（含继承链）</li>
 * </ul>
 *
 * <p><b>继承链查询</b>：章节 → 细纲 → 大纲（沿 tree 自下向上）
 *
 * <p><b>失败隔离原则</b>：{@link #attachAllByProject} 自动挂载失败不影响主生成流程
 * （仅记 warn log），但用户手动操作（{@link #attach} / {@link #detach}）失败会抛 {@link BizException}。
 *
 * @author novel-generator
 * @since P5 P0 (2026-08-12)
 */
@Slf4j
@Service("materialRelationService")
@RequiredArgsConstructor
public class MaterialRelationService {

    private final MaterialRelationMapper relationMapper;
    private final NovelMaterialMapper materialMapper;
    private final NovelOutlineMapper outlineMapper;
    private final NovelChapterOutlineMapper chapterOutlineMapper;
    private final NovelChapterMapper chapterMapper;

    // ============================================================
    // 自动挂载：生成完成时调用
    // ============================================================

    /**
     * 自动挂载全部素材（大纲/细纲生成完成时调用）。
     *
     * <p><b>失败隔离</b>：本方法包裹 try-catch，失败仅记 warn log 不抛异常，
     * 因为素材挂载是辅助功能，不应阻塞主生成流程。
     *
     * <p><b>事务边界</b>：{@code REQUIRES_NEW}，独立事务（避免污染主生成事务）。
     *
     * <p><b>清理策略</b>：先清理旧的 {@code sourceType=GENERATED} 自动挂载（避免重复挂载），
     * 再插入新的自动挂载。用户手动挂载（{@code sourceType=MANUAL}）不受影响。
     *
     * @param projectId   项目 id
     * @param targetType  目标类型（OUTLINE / CHAPTER_OUTLINE / CHAPTER）
     * @param targetId    目标 id
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public void attachAllByProject(Long projectId, String targetType, Long targetId) {
        if (projectId == null || targetType == null || targetId == null) {
            log.warn("[自动挂载] 参数为空 projectId={}, targetType={}, targetId={}",
                projectId, targetType, targetId);
            return;
        }

        try {
            // 1. 查该项目全部 status=2 素材
            List<NovelMaterialDO> materials = relationMapper.selectMaterialsByProject(projectId);
            if (materials.isEmpty()) {
                log.info("[自动挂载] 项目 {} 无可用素材，跳过挂载到 {}#{}", projectId, targetType, targetId);
                return;
            }

            // 2. 清理旧的 GENERATED 自动挂载
            List<Long> materialIds = materials.stream().map(NovelMaterialDO::getId).toList();
            int deleted = relationMapper.deleteByTargetAndMaterials(
                targetType, targetId, materialIds, NovelConstants.SOURCE_TYPE_GENERATED);
            if (deleted > 0) {
                log.info("[自动挂载] 清理 {} 条旧自动挂载记录 target={}#{}",
                    deleted, targetType, targetId);
            }

            // 3. 批量插入新的自动挂载
            List<MaterialRelationDO> relations = new ArrayList<>(materials.size());
            for (int i = 0; i < materials.size(); i++) {
                NovelMaterialDO m = materials.get(i);
                MaterialRelationDO rel = new MaterialRelationDO();
                rel.setMaterialId(m.getId());
                rel.setTargetType(targetType);
                rel.setTargetId(targetId);
                rel.setRole(NovelConstants.RELATION_ROLE_REFERENCE);
                rel.setSourceType(NovelConstants.SOURCE_TYPE_GENERATED);
                rel.setSortOrder((short) i);
                relations.add(rel);
            }
            int inserted = relationMapper.insertBatch(relations);
            log.info("[自动挂载] 项目 {} → {}#{} 挂载 {} 条素材",
                projectId, targetType, targetId, inserted);
        } catch (Exception e) {
            // 失败仅记 warn log，不抛（不阻塞主生成）
            log.warn("[自动挂载] 失败 projectId={}, targetType={}, targetId={}, err={}",
                projectId, targetType, targetId, e.getMessage(), e);
        }
    }

    // ============================================================
    // 手动挂载 / 解挂（用户操作）
    // ============================================================

    /**
     * 用户手动挂载单条素材到单一目标。
     *
     * @param materialId 素材 id
     * @param targetType 目标类型
     * @param targetId   目标 id
     * @param role       语义角色（REFERENCE / FORESHADOW / INSPIRATION）
     * @return 新创建的挂载关系 id
     * @throws BizException 素材不存在 / 目标不存在 / 已挂载
     */
    @Transactional(rollbackFor = Exception.class)
    @AuditEvent(
        eventType = NovelConstants.EVENT_MATERIAL_RELATION_ATTACHED,
        entityType = EntityType.NOVEL_MATERIAL_RELATION,
        entityIdSpel = "#result",
        remark = "'手动挂载素材 id=' + #materialId + ' 到 ' + #targetType + '#' + #targetId"
    )
    public Long attach(Long materialId, String targetType, Long targetId, String role) {
        // 1. 校验素材存在
        NovelMaterialDO material = materialMapper.selectById(materialId);
        if (material == null) {
            throw new BizException(ResultCode.NOVEL_MATERIAL_NOT_FOUND,
                "素材 id=" + materialId + " 不存在");
        }

        // 2. 校验目标存在（按 targetType 分流查）
        validateTargetExists(targetType, targetId);

        // 3. 校验未重复挂载
        List<MaterialRelationDO> existing = relationMapper.selectByTarget(targetType, targetId);
        boolean alreadyAttached = existing.stream()
            .anyMatch(r -> r.getMaterialId().equals(materialId));
        if (alreadyAttached) {
            throw new BizException(ResultCode.NOVEL_MATERIAL_ALREADY_ATTACHED,
                "素材 id=" + materialId + " 已挂载到 " + targetType + "#" + targetId);
        }

        // 4. 插入挂载
        MaterialRelationDO rel = new MaterialRelationDO();
        rel.setMaterialId(materialId);
        rel.setTargetType(targetType);
        rel.setTargetId(targetId);
        rel.setRole(role == null || role.isBlank()
            ? NovelConstants.RELATION_ROLE_REFERENCE
            : role);
        rel.setSourceType(NovelConstants.SOURCE_TYPE_MANUAL);
        rel.setSortOrder((short) 0);
        relationMapper.insert(rel);
        return rel.getId();
    }

    /**
     * 用户手动解挂单条挂载关系。
     *
     * <p>既可解挂 MANUAL 也可解挂 GENERATED（用户拥有完全控制权）。
     *
     * @param relationId 挂载关系 id
     * @throws BizException 挂载记录不存在
     */
    @Transactional(rollbackFor = Exception.class)
    @AuditEvent(
        eventType = NovelConstants.EVENT_MATERIAL_RELATION_DETACHED,
        entityType = EntityType.NOVEL_MATERIAL_RELATION,
        entityIdSpel = "#relationId",
        remark = "'解挂素材关联 id=' + #relationId"
    )
    public void detach(Long relationId) {
        MaterialRelationDO existing = relationMapper.selectById(relationId);
        if (existing == null) {
            throw new BizException(ResultCode.NOVEL_MATERIAL_RELATION_NOT_FOUND,
                "素材关联 id=" + relationId + " 不存在");
        }
        // 软删除（与项目软删除规范一致）
        relationMapper.deleteById(relationId);
        log.info("[素材解挂] 关系 id={} 已软删除", relationId);
    }

    // ============================================================
    // 查询：含继承链
    // ============================================================

    /**
     * 查某 target 直接挂载的素材（不含继承链）。
     *
     * <p>用于"列出某大纲挂了哪些素材"场景。
     */
    @Transactional(readOnly = true)
    public List<NovelMaterialDO> listByTarget(String targetType, Long targetId) {
        return relationMapper.selectMaterialsByTarget(targetType, targetId);
    }

    /**
     * 查某 target 直接挂载的素材（含继承链）。
     *
     * <p><b>继承链查询</b>（适用于章节）：
     * <pre>{@code
     * CHAPTER (chapterId)
     *   ├─ 直接挂载 target_type=CHAPTER, target_id=chapterId
     *   ├─ 细纲继承 target_type=CHAPTER_OUTLINE, target_id=chapter.chapterOutlineId
     *   └─ 大纲继承 target_type=OUTLINE, target_id=chapterOutline.outlineId
     * }</pre>
     *
     * @param targetType        主目标类型
     * @param targetId          主目标 id
     * @param inheritanceTypes  继承链类型列表（如 {@code [CHAPTER_OUTLINE, OUTLINE]}）
     * @param inheritanceIds    继承链 id 列表（与 types 一一对应）
     * @return 素材列表（去重，按类型优先级排序）
     */
    @Transactional(readOnly = true)
    public List<NovelMaterialDO> listByTargetWithInheritance(
        String targetType, Long targetId,
        List<String> inheritanceTypes, List<Long> inheritanceIds) {

        List<NovelMaterialDO> materials = relationMapper.selectMaterialsByTargetInheritance(
            targetType, targetId, inheritanceTypes, inheritanceIds);
        // 按类型优先级排序（SPI L4 渲染按此顺序）
        return materials.stream()
            .sorted((a, b) -> Integer.compare(
                resolvePriority(b.getType()),
                resolvePriority(a.getType())))
            .collect(Collectors.toList());
    }

    /**
     * 便捷方法：查某章节的全部素材（含继承链）。
     *
     * <p>自动根据 chapter.chapterOutlineId 展开继承链。
     */
    @Transactional(readOnly = true)
    public List<NovelMaterialDO> listForChapterWithInheritance(Long chapterId) {
        NovelChapterDO chapter = chapterMapper.selectById(chapterId);
        if (chapter == null) {
            throw new BizException(ResultCode.NOVEL_CHAPTER_NOT_FOUND,
                "章节 id=" + chapterId + " 不存在");
        }

        List<String> inheritanceTypes = new ArrayList<>(2);
        List<Long> inheritanceIds = new ArrayList<>(2);

        // 沿 chapter_outline 继承
        if (chapter.getChapterOutlineId() != null) {
            inheritanceTypes.add(NovelConstants.TARGET_TYPE_CHAPTER_OUTLINE);
            inheritanceIds.add(chapter.getChapterOutlineId());

            // 沿 outline 继承（二级继承）
            NovelChapterOutlineDO chapterOutline =
                chapterOutlineMapper.selectById(chapter.getChapterOutlineId());
            if (chapterOutline != null && chapterOutline.getOutlineId() != null) {
                inheritanceTypes.add(NovelConstants.TARGET_TYPE_OUTLINE);
                inheritanceIds.add(chapterOutline.getOutlineId());
            }
        }

        return listByTargetWithInheritance(
            NovelConstants.TARGET_TYPE_CHAPTER, chapterId,
            inheritanceTypes, inheritanceIds);
    }

    /**
     * 查某素材被哪些 target 引用。
     */
    @Transactional(readOnly = true)
    public List<MaterialRelationDO> listByMaterial(Long materialId) {
        return relationMapper.selectByMaterial(materialId);
    }

    /**
     * 查某 target 直接挂载的关联关系（含 id / sourceType 等元数据，不含素材内容）。
     *
     * <p>用于 UI 展示"哪些挂载是 AI 自动挂载 / 哪些是用户手动挂载"。
     */
    @Transactional(readOnly = true)
    public List<MaterialRelationDO> listRelationsByTarget(String targetType, Long targetId) {
        return relationMapper.selectByTarget(targetType, targetId);
    }

    /**
     * 批量查素材（按 ids）。
     */
    @Transactional(readOnly = true)
    public List<NovelMaterialDO> listMaterialsByIds(Collection<Long> ids) {
        if (ids == null || ids.isEmpty()) return List.of();
        return materialMapper.selectBatchIds(new LinkedHashSet<>(ids).stream().toList());
    }

    // ============================================================
    // 内部方法
    // ============================================================

    /**
     * 校验 target 存在（按 targetType 分流查）。
     */
    private void validateTargetExists(String targetType, Long targetId) {
        boolean exists = switch (targetType) {
            case NovelConstants.TARGET_TYPE_OUTLINE ->
                outlineMapper.selectById(targetId) != null;
            case NovelConstants.TARGET_TYPE_CHAPTER_OUTLINE ->
                chapterOutlineMapper.selectById(targetId) != null;
            case NovelConstants.TARGET_TYPE_CHAPTER ->
                chapterMapper.selectById(targetId) != null;
            case NovelConstants.TARGET_TYPE_VOLUME ->
                // P2 预留，直接返回 true
                true;
            default -> false;
        };
        if (!exists) {
            throw new BizException(ResultCode.DATA_NOT_FOUND,
                "目标 " + targetType + "#" + targetId + " 不存在");
        }
    }

    /**
     * 解析素材类型优先级。
     *
     * <p>对应 NovelConstants §10 SPI L4 渲染顺序。
     */
    private int resolvePriority(String type) {
        if (type == null) return NovelConstants.MATERIAL_TYPE_PRIORITY_DEFAULT;
        return switch (type.toUpperCase()) {
            case "CHARACTER" -> NovelConstants.MATERIAL_TYPE_PRIORITY_CHARACTER;
            case "SCENE" -> NovelConstants.MATERIAL_TYPE_PRIORITY_SCENE;
            case "WORLDVIEW", "WORLDBUILDING" -> NovelConstants.MATERIAL_TYPE_PRIORITY_WORLDVIEW;
            case "ITEM" -> NovelConstants.MATERIAL_TYPE_PRIORITY_ITEM;
            case "FORESHADOW" -> NovelConstants.MATERIAL_TYPE_PRIORITY_FORESHADOW;
            case "EVENT" -> NovelConstants.MATERIAL_TYPE_PRIORITY_EVENT;
            case "LOCATION" -> NovelConstants.MATERIAL_TYPE_PRIORITY_LOCATION;
            default -> NovelConstants.MATERIAL_TYPE_PRIORITY_DEFAULT;
        };
    }

    /**
     * 批量查挂载素材（按 ids 去重保序）。
     */
    @Transactional(readOnly = true)
    public List<NovelMaterialDO> listMaterialsDedupe(Collection<Long> materialIds) {
        if (materialIds == null || materialIds.isEmpty()) return List.of();
        Set<Long> dedupe = new LinkedHashSet<>(materialIds);
        List<NovelMaterialDO> all = materialMapper.selectBatchIds(dedupe.stream().toList());
        Map<Long, NovelMaterialDO> byId = all.stream()
            .collect(Collectors.toMap(NovelMaterialDO::getId, m -> m));
        List<NovelMaterialDO> ordered = new ArrayList<>(dedupe.size());
        for (Long id : dedupe) {
            NovelMaterialDO m = byId.get(id);
            if (m != null && !m.getDeleted().equals((short) 1)) {
                ordered.add(m);
            }
        }
        return ordered;
    }
}