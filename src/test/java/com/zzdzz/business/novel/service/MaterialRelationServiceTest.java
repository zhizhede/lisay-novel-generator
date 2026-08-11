package com.zzdzz.business.novel.service;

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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * MaterialRelationService 单元测试（Mockito 风格 · 无 docker 依赖）。
 *
 * <p>覆盖：
 * <ul>
 *   <li>{@code attachAllByProject}：成功路径 / 参数为空 / 异常隔离 / 清理旧自动挂载</li>
 *   <li>{@code attach}：手动挂载成功 / 素材不存在 / 目标不存在 / 已挂载重复 / role 默认值</li>
 *   <li>{@code detach}：解挂成功 / 挂载不存在</li>
 *   <li>{@code listByTargetWithInheritance}：按类型优先级排序</li>
 *   <li>{@code listForChapterWithInheritance}：一级继承 / 二级继承 / 章节不存在</li>
 *   <li>{@code listMaterialsDedupe}：去重保序 / 过滤软删</li>
 * </ul>
 *
 * @author novel-generator
 * @since P5 P0 (2026-08-12)
 */
@DisplayName("MaterialRelationService 素材关联")
class MaterialRelationServiceTest {

    private MaterialRelationMapper relationMapper;
    private NovelMaterialMapper materialMapper;
    private NovelOutlineMapper outlineMapper;
    private NovelChapterOutlineMapper chapterOutlineMapper;
    private NovelChapterMapper chapterMapper;
    private MaterialRelationService service;

    @BeforeEach
    void setUp() {
        relationMapper = mock(MaterialRelationMapper.class);
        materialMapper = mock(NovelMaterialMapper.class);
        outlineMapper = mock(NovelOutlineMapper.class);
        chapterOutlineMapper = mock(NovelChapterOutlineMapper.class);
        chapterMapper = mock(NovelChapterMapper.class);

        service = new MaterialRelationService(
            relationMapper, materialMapper, outlineMapper,
            chapterOutlineMapper, chapterMapper);
    }

    // ============================================================
    // attachAllByProject 自动挂载
    // ============================================================

    @Test
    @DisplayName("attachAllByProject 参数为空时安全返回")
    void attachAllByProject_nullParams_safeReturn() {
        // 不应抛任何异常
        assertDoesNotThrow(() -> service.attachAllByProject(null, "OUTLINE", 1L));
        assertDoesNotThrow(() -> service.attachAllByProject(1L, null, 1L));
        assertDoesNotThrow(() -> service.attachAllByProject(1L, "OUTLINE", null));
        verify(relationMapper, never()).insertBatch(any());
    }

    @Test
    @DisplayName("attachAllByProject 项目无素材时跳过")
    void attachAllByProject_emptyMaterials_skip() {
        when(relationMapper.selectMaterialsByProject(1L)).thenReturn(List.of());

        service.attachAllByProject(1L, NovelConstants.TARGET_TYPE_OUTLINE, 100L);

        verify(relationMapper, never()).insertBatch(any());
    }

    @Test
    @DisplayName("attachAllByProject 成功清理旧自动挂载并插入新挂载")
    void attachAllByProject_success() {
        NovelMaterialDO m1 = mockMaterial(1L, "CHARACTER");
        NovelMaterialDO m2 = mockMaterial(2L, "SCENE");
        NovelMaterialDO m3 = mockMaterial(3L, "FORESHADOW");
        when(relationMapper.selectMaterialsByProject(1L)).thenReturn(List.of(m1, m2, m3));
        when(relationMapper.deleteByTargetAndMaterials(anyString(), anyLong(), anyList(), anyString()))
            .thenReturn(0);
        when(relationMapper.insertBatch(anyList())).thenReturn(3);

        service.attachAllByProject(1L, NovelConstants.TARGET_TYPE_OUTLINE, 100L);

        // 验证清理旧的 GENERATED 自动挂载
        verify(relationMapper).deleteByTargetAndMaterials(
            eq("OUTLINE"), eq(100L), eq(List.of(1L, 2L, 3L)),
            eq(NovelConstants.SOURCE_TYPE_GENERATED));

        // 验证插入新挂载（GENERATED + REFERENCE + sortOrder=0/1/2）
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<MaterialRelationDO>> captor = ArgumentCaptor.forClass(List.class);
        verify(relationMapper).insertBatch(captor.capture());
        List<MaterialRelationDO> inserted = captor.getValue();
        assertEquals(3, inserted.size());
        assertEquals(1L, inserted.get(0).getMaterialId());
        assertEquals("OUTLINE", inserted.get(0).getTargetType());
        assertEquals(100L, inserted.get(0).getTargetId());
        assertEquals(NovelConstants.RELATION_ROLE_REFERENCE, inserted.get(0).getRole());
        assertEquals(NovelConstants.SOURCE_TYPE_GENERATED, inserted.get(0).getSourceType());
        assertEquals((short) 0, inserted.get(0).getSortOrder());
        assertEquals((short) 1, inserted.get(1).getSortOrder());
        assertEquals((short) 2, inserted.get(2).getSortOrder());
    }

    @Test
    @DisplayName("attachAllByProject 异常时不抛（仅记 warn log）")
    void attachAllByProject_exception_isolated() {
        when(relationMapper.selectMaterialsByProject(1L))
            .thenThrow(new RuntimeException("DB error"));

        // 不抛异常
        assertDoesNotThrow(() ->
            service.attachAllByProject(1L, NovelConstants.TARGET_TYPE_OUTLINE, 100L));
    }

    // ============================================================
    // attach 手动挂载
    // ============================================================

    @Test
    @DisplayName("attach 成功返回挂载 id")
    void attach_success() {
        NovelMaterialDO material = mockMaterial(1L, "CHARACTER");
        NovelOutlineDO outline = new NovelOutlineDO();
        outline.setId(100L);
        outline.setProjectId(1L);
        outline.setTitle("大纲");

        when(materialMapper.selectById(1L)).thenReturn(material);
        when(outlineMapper.selectById(100L)).thenReturn(outline);
        when(relationMapper.selectByTarget("OUTLINE", 100L)).thenReturn(List.of());
        when(relationMapper.insert(any(MaterialRelationDO.class))).thenAnswer(inv -> {
            MaterialRelationDO rel = inv.getArgument(0);
            rel.setId(999L);
            return 1;
        });

        Long id = service.attach(1L, "OUTLINE", 100L, "REFERENCE");

        assertEquals(999L, id);
        verify(relationMapper).insert(any(MaterialRelationDO.class));
    }

    @Test
    @DisplayName("attach 素材不存在抛 NOVEL_MATERIAL_NOT_FOUND")
    void attach_materialNotFound_throws() {
        when(materialMapper.selectById(1L)).thenReturn(null);

        BizException ex = assertThrows(BizException.class,
            () -> service.attach(1L, "OUTLINE", 100L, "REFERENCE"));
        assertEquals(ResultCode.NOVEL_MATERIAL_NOT_FOUND.getCode(), ex.getCode());
    }

    @Test
    @DisplayName("attach 目标不存在抛 DATA_NOT_FOUND")
    void attach_targetNotFound_throws() {
        NovelMaterialDO material = mockMaterial(1L, "CHARACTER");
        when(materialMapper.selectById(1L)).thenReturn(material);
        when(outlineMapper.selectById(100L)).thenReturn(null);

        BizException ex = assertThrows(BizException.class,
            () -> service.attach(1L, "OUTLINE", 100L, "REFERENCE"));
        assertEquals(ResultCode.DATA_NOT_FOUND.getCode(), ex.getCode());
    }

    @Test
    @DisplayName("attach 重复挂载抛 NOVEL_MATERIAL_ALREADY_ATTACHED")
    void attach_alreadyAttached_throws() {
        NovelMaterialDO material = mockMaterial(1L, "CHARACTER");
        NovelOutlineDO outline = new NovelOutlineDO();
        outline.setId(100L);

        MaterialRelationDO existing = new MaterialRelationDO();
        existing.setMaterialId(1L);

        when(materialMapper.selectById(1L)).thenReturn(material);
        when(outlineMapper.selectById(100L)).thenReturn(outline);
        when(relationMapper.selectByTarget("OUTLINE", 100L)).thenReturn(List.of(existing));

        BizException ex = assertThrows(BizException.class,
            () -> service.attach(1L, "OUTLINE", 100L, "REFERENCE"));
        assertEquals(ResultCode.NOVEL_MATERIAL_ALREADY_ATTACHED.getCode(), ex.getCode());
    }

    @Test
    @DisplayName("attach role 为空时使用默认值 REFERENCE")
    void attach_blankRole_useDefault() {
        NovelMaterialDO material = mockMaterial(1L, "CHARACTER");
        NovelOutlineDO outline = new NovelOutlineDO();
        outline.setId(100L);

        when(materialMapper.selectById(1L)).thenReturn(material);
        when(outlineMapper.selectById(100L)).thenReturn(outline);
        when(relationMapper.selectByTarget("OUTLINE", 100L)).thenReturn(List.of());
        when(relationMapper.insert(any(MaterialRelationDO.class))).thenReturn(1);

        service.attach(1L, "OUTLINE", 100L, null);
        service.attach(1L, "OUTLINE", 100L, "  ");
        service.attach(1L, "OUTLINE", 100L, "");

        ArgumentCaptor<MaterialRelationDO> captor = ArgumentCaptor.forClass(MaterialRelationDO.class);
        verify(relationMapper, times(3)).insert(captor.capture());
        for (MaterialRelationDO rel : captor.getAllValues()) {
            assertEquals(NovelConstants.RELATION_ROLE_REFERENCE, rel.getRole());
        }
    }

    @Test
    @DisplayName("attach CHAPTER_OUTLINE 类型路由到 chapterOutlineMapper")
    void attach_chapterOutline_route() {
        NovelMaterialDO material = mockMaterial(1L, "CHARACTER");
        NovelChapterOutlineDO outline = new NovelChapterOutlineDO();
        outline.setId(200L);

        when(materialMapper.selectById(1L)).thenReturn(material);
        when(chapterOutlineMapper.selectById(200L)).thenReturn(outline);
        when(relationMapper.selectByTarget("CHAPTER_OUTLINE", 200L)).thenReturn(List.of());
        when(relationMapper.insert(any(MaterialRelationDO.class))).thenReturn(1);

        service.attach(1L, "CHAPTER_OUTLINE", 200L, "REFERENCE");

        verify(chapterOutlineMapper).selectById(200L);
        verify(outlineMapper, never()).selectById(anyLong());
    }

    @Test
    @DisplayName("attach CHAPTER 类型路由到 chapterMapper")
    void attach_chapter_route() {
        NovelMaterialDO material = mockMaterial(1L, "CHARACTER");
        NovelChapterDO chapter = new NovelChapterDO();
        chapter.setId(300L);

        when(materialMapper.selectById(1L)).thenReturn(material);
        when(chapterMapper.selectById(300L)).thenReturn(chapter);
        when(relationMapper.selectByTarget("CHAPTER", 300L)).thenReturn(List.of());
        when(relationMapper.insert(any(MaterialRelationDO.class))).thenReturn(1);

        service.attach(1L, "CHAPTER", 300L, "REFERENCE");

        verify(chapterMapper).selectById(300L);
    }

    @Test
    @DisplayName("attach VOLUME 类型总是返回 true（P2 预留）")
    void attach_volume_passesValidation() {
        NovelMaterialDO material = mockMaterial(1L, "CHARACTER");
        when(materialMapper.selectById(1L)).thenReturn(material);
        when(relationMapper.selectByTarget("VOLUME", 400L)).thenReturn(List.of());
        when(relationMapper.insert(any(MaterialRelationDO.class))).thenReturn(1);

        // VOLUME 不进任何 mapper 校验
        service.attach(1L, "VOLUME", 400L, "REFERENCE");

        verifyNoInteractions(outlineMapper, chapterOutlineMapper, chapterMapper);
    }

    // ============================================================
    // detach 解挂
    // ============================================================

    @Test
    @DisplayName("detach 成功软删除挂载记录")
    void detach_success() {
        MaterialRelationDO existing = new MaterialRelationDO();
        existing.setId(500L);
        existing.setMaterialId(1L);
        when(relationMapper.selectById(500L)).thenReturn(existing);

        service.detach(500L);

        verify(relationMapper).deleteById(500L);
    }

    @Test
    @DisplayName("detach 挂载不存在抛 NOVEL_MATERIAL_RELATION_NOT_FOUND")
    void detach_notFound_throws() {
        when(relationMapper.selectById(500L)).thenReturn(null);

        BizException ex = assertThrows(BizException.class, () -> service.detach(500L));
        assertEquals(ResultCode.NOVEL_MATERIAL_RELATION_NOT_FOUND.getCode(), ex.getCode());
        verify(relationMapper, never()).deleteById(anyLong());
    }

    // ============================================================
    // 查询：类型优先级排序
    // ============================================================

    @Test
    @DisplayName("listByTargetWithInheritance 按类型优先级排序（CHARACTER > SCENE > FORESHADOW > LOCATION）")
    void listByTargetWithInheritance_sortedByPriority() {
        NovelMaterialDO character = mockMaterial(1L, "CHARACTER");
        NovelMaterialDO scene = mockMaterial(2L, "SCENE");
        NovelMaterialDO foreshadow = mockMaterial(3L, "FORESHADOW");
        NovelMaterialDO location = mockMaterial(4L, "LOCATION");

        // mapper 故意打乱顺序返回
        when(relationMapper.selectMaterialsByTargetInheritance(
            eq("CHAPTER"), eq(10L), anyList(), anyList()))
            .thenReturn(List.of(location, foreshadow, character, scene));

        List<NovelMaterialDO> sorted = service.listByTargetWithInheritance(
            "CHAPTER", 10L, List.of("CHAPTER_OUTLINE"), List.of(20L));

        // 验证顺序：CHARACTER > SCENE > FORESHADOW > LOCATION
        assertEquals(4, sorted.size());
        assertEquals("CHARACTER", sorted.get(0).getType());
        assertEquals("SCENE", sorted.get(1).getType());
        assertEquals("FORESHADOW", sorted.get(2).getType());
        assertEquals("LOCATION", sorted.get(3).getType());
    }

    @Test
    @DisplayName("listByTargetWithInheritance null type 兜底为默认优先级")
    void listByTargetWithInheritance_nullType_useDefaultPriority() {
        NovelMaterialDO nullType = mockMaterial(1L, null);
        NovelMaterialDO character = mockMaterial(2L, "CHARACTER");

        when(relationMapper.selectMaterialsByTargetInheritance(
            eq("OUTLINE"), eq(10L), anyList(), anyList()))
            .thenReturn(List.of(nullType, character));

        List<NovelMaterialDO> sorted = service.listByTargetWithInheritance(
            "OUTLINE", 10L, List.of(), List.of());

        assertEquals("CHARACTER", sorted.get(0).getType());
        assertNull(sorted.get(1).getType());
    }

    // ============================================================
    // listForChapterWithInheritance
    // ============================================================

    @Test
    @DisplayName("listForChapterWithInheritance 一级继承（CHAPTER_OUTLINE）")
    void listForChapterWithInheritance_oneLevel() {
        NovelChapterDO chapter = new NovelChapterDO();
        chapter.setId(10L);
        chapter.setChapterOutlineId(20L);

        NovelMaterialDO m1 = mockMaterial(1L, "CHARACTER");
        when(chapterMapper.selectById(10L)).thenReturn(chapter);
        when(relationMapper.selectMaterialsByTargetInheritance(
            eq("CHAPTER"), eq(10L), eq(List.of("CHAPTER_OUTLINE")), eq(List.of(20L))))
            .thenReturn(List.of(m1));

        List<NovelMaterialDO> result = service.listForChapterWithInheritance(10L);

        assertEquals(1, result.size());
        verify(relationMapper).selectMaterialsByTargetInheritance(
            eq("CHAPTER"), eq(10L), eq(List.of("CHAPTER_OUTLINE")), eq(List.of(20L)));
    }

    @Test
    @DisplayName("listForChapterWithInheritance 二级继承（CHAPTER_OUTLINE + OUTLINE）")
    void listForChapterWithInheritance_twoLevel() {
        NovelChapterDO chapter = new NovelChapterDO();
        chapter.setId(10L);
        chapter.setChapterOutlineId(20L);

        NovelChapterOutlineDO chapterOutline = new NovelChapterOutlineDO();
        chapterOutline.setId(20L);
        chapterOutline.setOutlineId(30L);

        when(chapterMapper.selectById(10L)).thenReturn(chapter);
        when(chapterOutlineMapper.selectById(20L)).thenReturn(chapterOutline);
        when(relationMapper.selectMaterialsByTargetInheritance(
            eq("CHAPTER"), eq(10L), anyList(), anyList()))
            .thenReturn(List.of());

        service.listForChapterWithInheritance(10L);

        ArgumentCaptor<List<String>> typesCap = ArgumentCaptor.forClass(List.class);
        ArgumentCaptor<List<Long>> idsCap = ArgumentCaptor.forClass(List.class);
        verify(relationMapper).selectMaterialsByTargetInheritance(
            eq("CHAPTER"), eq(10L), typesCap.capture(), idsCap.capture());
        assertEquals(List.of("CHAPTER_OUTLINE", "OUTLINE"), typesCap.getValue());
        assertEquals(List.of(20L, 30L), idsCap.getValue());
    }

    @Test
    @DisplayName("listForChapterWithInheritance chapterOutlineId 为空时不展开继承")
    void listForChapterWithInheritance_noChapterOutline() {
        NovelChapterDO chapter = new NovelChapterDO();
        chapter.setId(10L);
        chapter.setChapterOutlineId(null);

        when(chapterMapper.selectById(10L)).thenReturn(chapter);
        when(relationMapper.selectMaterialsByTargetInheritance(
            eq("CHAPTER"), eq(10L), eq(List.of()), eq(List.of())))
            .thenReturn(List.of());

        service.listForChapterWithInheritance(10L);

        verifyNoInteractions(chapterOutlineMapper);
    }

    @Test
    @DisplayName("listForChapterWithInheritance 章节不存在抛 NOVEL_CHAPTER_NOT_FOUND")
    void listForChapterWithInheritance_chapterNotFound_throws() {
        when(chapterMapper.selectById(10L)).thenReturn(null);

        BizException ex = assertThrows(BizException.class,
            () -> service.listForChapterWithInheritance(10L));
        assertEquals(ResultCode.NOVEL_CHAPTER_NOT_FOUND.getCode(), ex.getCode());
    }

    // ============================================================
    // listMaterialsDedupe
    // ============================================================

    @Test
    @DisplayName("listMaterialsDedupe 去重保序 + 过滤软删")
    void listMaterialsDedupe_dedupAndOrder() {
        NovelMaterialDO m1 = mockMaterial(1L, "CHARACTER");
        NovelMaterialDO m2 = mockMaterial(2L, "SCENE");
        NovelMaterialDO m3Deleted = mockMaterial(3L, "FORESHADOW");
        when(m3Deleted.getDeleted()).thenReturn((short) 1);

        when(materialMapper.selectBatchIds(anyList()))
            .thenReturn(List.of(m1, m2, m3Deleted));

        List<NovelMaterialDO> result = service.listMaterialsDedupe(List.of(1L, 2L, 3L, 1L, 2L));

        // 验证顺序：1 → 2 → 3（去重后），且 m3 软删被过滤
        assertEquals(2, result.size());
        assertEquals(1L, result.get(0).getId());
        assertEquals(2L, result.get(1).getId());
    }

    @Test
    @DisplayName("listMaterialsDedupe 空集合返回空列表")
    void listMaterialsDedupe_empty() {
        assertEquals(0, service.listMaterialsDedupe(List.of()).size());
        assertEquals(0, service.listMaterialsDedupe(null).size());
        verify(materialMapper, never()).selectBatchIds(anyList());
    }

    // ============================================================
    // 辅助：构造 mock 素材
    // ============================================================

    private NovelMaterialDO mockMaterial(Long id, String type) {
        NovelMaterialDO m = mock(NovelMaterialDO.class);
        when(m.getId()).thenReturn(id);
        when(m.getType()).thenReturn(type);
        when(m.getProjectId()).thenReturn(1L);
        when(m.getDeleted()).thenReturn((short) 0);
        when(m.getStatus()).thenReturn((short) 2);
        return m;
    }
}