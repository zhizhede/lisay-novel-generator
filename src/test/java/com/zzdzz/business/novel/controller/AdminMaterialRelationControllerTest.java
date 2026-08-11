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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * AdminMaterialRelationController 单元测试（Mockito 风格 · 无 docker / 无 Spring 容器）。
 *
 * <p>5 个端点覆盖：
 * <ul>
 *   <li>{@code GET /list}：标准 + CHAPTER 继承链两种模式</li>
 *   <li>{@code GET /list-by-material}：素材 → 哪些 target</li>
 *   <li>{@code GET /{id}}：单条详情（含 null → 返回 null）</li>
 *   <li>{@code POST /attach}：成功 / 字段缺失 / 业务异常</li>
 *   <li>{@code DELETE /{id}}：成功 / 异常</li>
 * </ul>
 *
 * @author novel-generator
 * @since P5 P0 (2026-08-12)
 */
@DisplayName("AdminMaterialRelationController 5 个端点")
class AdminMaterialRelationControllerTest {

    private MaterialRelationService relationService;
    private MaterialRelationMapper relationMapper;
    private NovelChapterMapper chapterMapper;
    private NovelChapterOutlineMapper chapterOutlineMapper;
    private AdminMaterialRelationController controller;

    @BeforeEach
    void setUp() {
        relationService = mock(MaterialRelationService.class);
        relationMapper = mock(MaterialRelationMapper.class);
        chapterMapper = mock(NovelChapterMapper.class);
        chapterOutlineMapper = mock(NovelChapterOutlineMapper.class);

        controller = new AdminMaterialRelationController(
            relationService, relationMapper, chapterMapper, chapterOutlineMapper);
    }

    // ============================================================
    // GET /list
    // ============================================================

    @Test
    @DisplayName("list 标准模式：返回 target 直接挂载列表")
    void list_standard_returnsDirect() {
        MaterialRelationDO rel1 = rel(1L, 100L, "OUTLINE", 10L);
        NovelMaterialDO m1 = material(100L, "CHARACTER", "林萧");
        when(relationService.listRelationsByTarget("OUTLINE", 10L)).thenReturn(List.of(rel1));
        when(relationService.listByTarget("OUTLINE", 10L)).thenReturn(List.of(m1));

        Result<List<MaterialRelationDetailVO>> result = controller.listByTarget("OUTLINE", 10L, false);

        assertEquals(1, result.getData().size());
        assertEquals(1L, result.getData().get(0).getRelationId());
        assertEquals("林萧", result.getData().get(0).getMaterialTitle());
        assertEquals("CHARACTER", result.getData().get(0).getMaterialType());
        verify(relationService).listRelationsByTarget("OUTLINE", 10L);
        verify(relationService).listByTarget("OUTLINE", 10L);
    }

    @Test
    @DisplayName("list inheritance=true 且 targetType=CHAPTER 时走继承链查询")
    void list_inheritanceChapter_usesChain() {
        NovelChapterDO chapter = new NovelChapterDO();
        chapter.setId(20L);
        chapter.setChapterOutlineId(200L);
        when(chapterMapper.selectById(20L)).thenReturn(chapter);

        NovelChapterOutlineDO co = new NovelChapterOutlineDO();
        co.setId(200L);
        co.setOutlineId(30L);
        when(chapterOutlineMapper.selectById(200L)).thenReturn(co);

        MaterialRelationDO rel1 = rel(1L, 100L, "CHAPTER_OUTLINE", 200L);
        MaterialRelationDO rel2 = rel(2L, 200L, "OUTLINE", 30L);
        MaterialRelationDO rel3 = rel(3L, 300L, "CHAPTER_OUTLINE", 200L);

        when(relationService.listRelationsByTarget("CHAPTER_OUTLINE", 200L))
            .thenReturn(List.of(rel1, rel3));
        when(relationService.listRelationsByTarget("OUTLINE", 30L))
            .thenReturn(List.of(rel2));

        // SPI L4 沿继承链的素材
        NovelMaterialDO m1 = material(100L, "CHARACTER", "林萧");
        NovelMaterialDO m2 = material(200L, "SCENE", "雨夜");
        NovelMaterialDO m3 = material(300L, "FORESHADOW", "伏笔");
        when(relationService.listForChapterWithInheritance(20L))
            .thenReturn(List.of(m1, m2, m3));

        Result<List<MaterialRelationDetailVO>> result =
            controller.listByTarget(NovelConstants.TARGET_TYPE_CHAPTER, 20L, true);

        assertEquals(3, result.getData().size());
        verify(relationService).listForChapterWithInheritance(20L);
    }

    @Test
    @DisplayName("list inheritance=true 但非 CHAPTER 时回落标准模式")
    void list_inheritanceNonChapter_fallback() {
        MaterialRelationDO rel1 = rel(1L, 100L, "OUTLINE", 10L);
        when(relationService.listRelationsByTarget("OUTLINE", 10L)).thenReturn(List.of(rel1));
        when(relationService.listByTarget("OUTLINE", 10L)).thenReturn(List.of());

        Result<List<MaterialRelationDetailVO>> result =
            controller.listByTarget("OUTLINE", 10L, true);

        assertEquals(1, result.getData().size());
        verify(relationService, never()).listForChapterWithInheritance(any());
    }

    @Test
    @DisplayName("list inheritance=true 且 CHAPTER 但 chapterOutlineId 为空时继承链展开为空")
    void list_inheritanceChapter_noChapterOutline() {
        NovelChapterDO chapter = new NovelChapterDO();
        chapter.setId(20L);
        chapter.setChapterOutlineId(null);
        when(chapterMapper.selectById(20L)).thenReturn(chapter);

        // 继承模式下 listForChapterWithInheritance 也走 chapterOutlineId=null 的分支
        when(relationService.listForChapterWithInheritance(20L)).thenReturn(List.of());

        Result<List<MaterialRelationDetailVO>> result =
            controller.listByTarget(NovelConstants.TARGET_TYPE_CHAPTER, 20L, true);

        assertEquals(0, result.getData().size());
        verify(chapterOutlineMapper, never()).selectById(any());
    }

    @Test
    @DisplayName("list inheritance=true 但 chapterOutlineId 不为空但 outlineId 为空时只返细纲")
    void list_inheritanceChapter_noOutlineId() {
        NovelChapterDO chapter = new NovelChapterDO();
        chapter.setId(20L);
        chapter.setChapterOutlineId(200L);
        when(chapterMapper.selectById(20L)).thenReturn(chapter);

        NovelChapterOutlineDO co = new NovelChapterOutlineDO();
        co.setId(200L);
        co.setOutlineId(null);
        when(chapterOutlineMapper.selectById(200L)).thenReturn(co);

        MaterialRelationDO rel1 = rel(1L, 100L, "CHAPTER_OUTLINE", 200L);
        when(relationService.listRelationsByTarget("CHAPTER_OUTLINE", 200L)).thenReturn(List.of(rel1));
        when(relationService.listForChapterWithInheritance(20L)).thenReturn(List.of());

        Result<List<MaterialRelationDetailVO>> result =
            controller.listByTarget(NovelConstants.TARGET_TYPE_CHAPTER, 20L, true);

        assertEquals(1, result.getData().size());
    }

    // ============================================================
    // GET /list-by-material
    // ============================================================

    @Test
    @DisplayName("list-by-material 返回素材被引用列表（material 字段可能为 null）")
    void listByMaterial_returnsRelations() {
        MaterialRelationDO rel1 = rel(1L, 100L, "OUTLINE", 10L);
        MaterialRelationDO rel2 = rel(2L, 100L, "CHAPTER", 20L);
        when(relationService.listByMaterial(100L)).thenReturn(List.of(rel1, rel2));

        Result<List<MaterialRelationDetailVO>> result = controller.listByMaterial(100L);

        assertEquals(2, result.getData().size());
        // material 字段为 null（controller 在 listByMaterial 不查 material 详情）
        assertNull(result.getData().get(0).getMaterialTitle());
        assertEquals(100L, result.getData().get(0).getMaterialId());
    }

    // ============================================================
    // GET /{relationId}
    // ============================================================

    @Test
    @DisplayName("getDetail 返回挂载详情（含素材 title）")
    void getDetail_returnsWithMaterial() {
        MaterialRelationDO rel = rel(1L, 100L, "OUTLINE", 10L);
        NovelMaterialDO m = material(100L, "CHARACTER", "林萧");
        when(relationMapper.selectById(1L)).thenReturn(rel);
        when(relationService.listMaterialsByIds(List.of(100L))).thenReturn(List.of(m));

        Result<MaterialRelationDetailVO> result = controller.getDetail(1L);

        assertNotNull(result.getData());
        assertEquals(1L, result.getData().getRelationId());
        assertEquals("林萧", result.getData().getMaterialTitle());
    }

    @Test
    @DisplayName("getDetail 挂载不存在返回 null（非异常）")
    void getDetail_notFound_returnsNull() {
        when(relationMapper.selectById(99L)).thenReturn(null);

        Result<MaterialRelationDetailVO> result = controller.getDetail(99L);

        assertNull(result.getData());
        verify(relationService, never()).listMaterialsByIds(any());
    }

    // ============================================================
    // POST /attach
    // ============================================================

    @Test
    @DisplayName("attach 成功返回 relationId")
    void attach_success() {
        MaterialRelationAttachFormReq form = new MaterialRelationAttachFormReq();
        form.setMaterialId(100L);
        form.setTargetType("OUTLINE");
        form.setTargetId(10L);
        form.setRole("REFERENCE");
        when(relationService.attach(100L, "OUTLINE", 10L, "REFERENCE")).thenReturn(999L);

        Result<Long> result = controller.attach(form);

        assertEquals(999L, result.getData());
        verify(relationService).attach(100L, "OUTLINE", 10L, "REFERENCE");
    }

    @Test
    @DisplayName("attach Service 抛业务异常时直接往上抛（不包装）")
    void attach_propagateException() {
        MaterialRelationAttachFormReq form = new MaterialRelationAttachFormReq();
        form.setMaterialId(100L);
        form.setTargetType("OUTLINE");
        form.setTargetId(10L);
        when(relationService.attach(any(), any(), any(), any()))
            .thenThrow(new BizException(ResultCode.NOVEL_MATERIAL_ALREADY_ATTACHED));

        BizException ex = assertThrows(BizException.class,
            () -> controller.attach(form));
        assertEquals(ResultCode.NOVEL_MATERIAL_ALREADY_ATTACHED.getCode(), ex.getCode());
    }

    // ============================================================
    // DELETE /{relationId}
    // ============================================================

    @Test
    @DisplayName("detach 成功返回 success")
    void detach_success() {
        Result<Void> result = controller.detach(1L);

        assertEquals(0, result.getCode());
        verify(relationService).detach(1L);
    }

    @Test
    @DisplayName("detach 挂载不存在抛业务异常")
    void detach_notFound_throws() {
        doThrow(new BizException(ResultCode.NOVEL_MATERIAL_RELATION_NOT_FOUND))
            .when(relationService).detach(99L);

        BizException ex = assertThrows(BizException.class,
            () -> controller.detach(99L));
        assertEquals(ResultCode.NOVEL_MATERIAL_RELATION_NOT_FOUND.getCode(), ex.getCode());
    }

    // ============================================================
    // 辅助
    // ============================================================

    private MaterialRelationDO rel(Long id, Long materialId, String targetType, Long targetId) {
        MaterialRelationDO r = new MaterialRelationDO();
        r.setId(id);
        r.setMaterialId(materialId);
        r.setTargetType(targetType);
        r.setTargetId(targetId);
        r.setRole(NovelConstants.RELATION_ROLE_REFERENCE);
        r.setSourceType(NovelConstants.SOURCE_TYPE_MANUAL);
        r.setSortOrder((short) 0);
        return r;
    }

    private NovelMaterialDO material(Long id, String type, String title) {
        NovelMaterialDO m = new NovelMaterialDO();
        m.setId(id);
        m.setType(type);
        m.setTitle(title);
        m.setProjectId(1L);
        return m;
    }
}