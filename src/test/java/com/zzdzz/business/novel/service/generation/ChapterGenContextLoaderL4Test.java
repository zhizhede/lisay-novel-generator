package com.zzdzz.business.novel.service.generation;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zzdzz.business.novel.api.dto.CharacterProfile;
import com.zzdzz.business.novel.persistence.entity.NovelChapterDO;
import com.zzdzz.business.novel.persistence.entity.NovelChapterOutlineDO;
import com.zzdzz.business.novel.persistence.entity.NovelChapterVersionDO;
import com.zzdzz.business.novel.persistence.entity.NovelCharacterDO;
import com.zzdzz.business.novel.persistence.entity.NovelCharacterRelationshipDO;
import com.zzdzz.business.novel.persistence.entity.NovelOutlineDO;
import com.zzdzz.business.novel.persistence.entity.NovelProjectDO;
import com.zzdzz.business.novel.persistence.entity.NovelWorldbuildingDO;
import com.zzdzz.business.novel.persistence.mapper.NovelChapterMapper;
import com.zzdzz.business.novel.persistence.mapper.NovelChapterOutlineMapper;
import com.zzdzz.business.novel.persistence.mapper.NovelChapterVersionMapper;
import com.zzdzz.business.novel.persistence.mapper.NovelCharacterMapper;
import com.zzdzz.business.novel.persistence.mapper.NovelCharacterRelationshipMapper;
import com.zzdzz.business.novel.persistence.mapper.NovelOutlineMapper;
import com.zzdzz.business.novel.persistence.mapper.NovelProjectMapper;
import com.zzdzz.business.novel.persistence.mapper.NovelWorldbuildingMapper;
import com.zzdzz.business.novel.service.MaterialRelationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * ChapterGenContextLoader SPI L4 单元测试（Mockito 风格 · 无 docker 依赖）。
 *
 * <p>专注验证：
 * <ul>
 *   <li>{@code materials} 字段被正确注入到 {@link ChapterGenContext}</li>
 *   <li>{@code materialContextRenderer.renderForChapter} 被调用一次</li>
 *   <li>渲染失败时被异常隔离（不抛 + 默认占位文）</li>
 *   <li>渲染结果为空时显示"本章暂无关联素材"</li>
 *   <li>8000 token 预算在 ChapterGenContext 字段中可识别（L1/L2/L3/L4/写作禁令）</li>
 * </ul>
 *
 * @author novel-generator
 * @since P5 P0 (2026-08-12)
 */
@DisplayName("ChapterGenContextLoader SPI L4 素材注入")
class ChapterGenContextLoaderL4Test {

    private NovelProjectMapper projectMapper;
    private NovelOutlineMapper outlineMapper;
    private NovelChapterOutlineMapper chapterOutlineMapper;
    private NovelCharacterMapper characterMapper;
    private NovelCharacterRelationshipMapper characterRelationshipMapper;
    private NovelChapterMapper chapterMapper;
    private NovelChapterVersionMapper chapterVersionMapper;
    private NovelWorldbuildingMapper worldbuildingMapper;
    private ObjectMapper objectMapper;
    private MaterialRelationService materialRelationService;
    private MaterialContextRenderer materialContextRenderer;

    private ChapterGenContextLoader loader;

    @BeforeEach
    void setUp() {
        projectMapper = mock(NovelProjectMapper.class);
        outlineMapper = mock(NovelOutlineMapper.class);
        chapterOutlineMapper = mock(NovelChapterOutlineMapper.class);
        characterMapper = mock(NovelCharacterMapper.class);
        characterRelationshipMapper = mock(NovelCharacterRelationshipMapper.class);
        chapterMapper = mock(NovelChapterMapper.class);
        chapterVersionMapper = mock(NovelChapterVersionMapper.class);
        worldbuildingMapper = mock(NovelWorldbuildingMapper.class);
        objectMapper = new ObjectMapper();
        materialRelationService = mock(MaterialRelationService.class);
        materialContextRenderer = mock(MaterialContextRenderer.class);

        loader = new ChapterGenContextLoader(
            projectMapper, outlineMapper, chapterOutlineMapper, characterMapper,
            characterRelationshipMapper, chapterMapper, chapterVersionMapper,
            worldbuildingMapper, objectMapper, materialRelationService, materialContextRenderer);
    }

    // ============================================================
    // materials 字段注入
    // ============================================================

    @Test
    @DisplayName("loadForChapter 把渲染结果注入 materials 字段")
    void loadForChapter_materialsInjected() {
        // given
        NovelChapterDO chapter = newChapter(10L, 1L, 5, "第五章", 100L);
        when(chapterMapper.selectById(10L)).thenReturn(chapter);
        when(projectMapper.selectById(1L)).thenReturn(newProject(1L, "小说"));
        when(chapterOutlineMapper.selectById(100L)).thenReturn(newChapterOutline(100L, 5, "大纲"));

        // SPI L1: 角色列表
        when(characterMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of());
        when(characterMapper.selectById(any())).thenReturn(null);

        // SPI L2: 前章
        when(chapterMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of());

        // SPI L3
        when(worldbuildingMapper.selectOne(any(LambdaQueryWrapper.class))).thenReturn(null);
        when(characterRelationshipMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of());

        // SPI L4
        String expectedMaterials = "### [角色] 林萧\n- 外人印象: 冷静\n- 终极恐惧: 被抛弃";
        when(materialContextRenderer.renderForChapter(10L)).thenReturn(expectedMaterials);

        // when
        ChapterGenContext ctx = loader.loadForChapter(10L, "");

        // then
        assertEquals(expectedMaterials, ctx.getMaterials());
        verify(materialContextRenderer).renderForChapter(10L);
    }

    @Test
    @DisplayName("loadForChapter materials 渲染异常时隔离（不抛 + 默认占位）")
    void loadForChapter_materialsFailure_isolated() {
        NovelChapterDO chapter = newChapter(10L, 1L, 5, "第五章", 100L);
        when(chapterMapper.selectById(10L)).thenReturn(chapter);
        when(projectMapper.selectById(1L)).thenReturn(newProject(1L, "小说"));
        when(chapterOutlineMapper.selectById(100L)).thenReturn(newChapterOutline(100L, 5, "大纲"));
        when(characterMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of());
        when(characterMapper.selectById(any())).thenReturn(null);
        when(chapterMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of());
        when(worldbuildingMapper.selectOne(any(LambdaQueryWrapper.class))).thenReturn(null);
        when(characterRelationshipMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of());

        // 模拟 SPI L4 渲染抛异常
        when(materialContextRenderer.renderForChapter(10L))
            .thenThrow(new RuntimeException("LLM 限流"));

        // when & then：不抛
        ChapterGenContext ctx = assertDoesNotThrow(() -> loader.loadForChapter(10L, ""));

        // 默认占位文
        assertEquals("（本章暂无关联素材）", ctx.getMaterials());
    }

    @Test
    @DisplayName("loadForChapter materials 渲染为空时使用默认占位文")
    void loadForChapter_materialsEmpty_usePlaceholder() {
        NovelChapterDO chapter = newChapter(10L, 1L, 5, "第五章", 100L);
        when(chapterMapper.selectById(10L)).thenReturn(chapter);
        when(projectMapper.selectById(1L)).thenReturn(newProject(1L, "小说"));
        when(chapterOutlineMapper.selectById(100L)).thenReturn(newChapterOutline(100L, 5, "大纲"));
        when(characterMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of());
        when(characterMapper.selectById(any())).thenReturn(null);
        when(chapterMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of());
        when(worldbuildingMapper.selectOne(any(LambdaQueryWrapper.class))).thenReturn(null);
        when(characterRelationshipMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of());

        when(materialContextRenderer.renderForChapter(10L)).thenReturn("");

        ChapterGenContext ctx = loader.loadForChapter(10L, "");

        assertEquals("（本章暂无关联素材）", ctx.getMaterials());
    }

    @Test
    @DisplayName("loadForChapter materials 渲染为 null 时使用默认占位文")
    void loadForChapter_materialsNull_usePlaceholder() {
        NovelChapterDO chapter = newChapter(10L, 1L, 5, "第五章", 100L);
        when(chapterMapper.selectById(10L)).thenReturn(chapter);
        when(projectMapper.selectById(1L)).thenReturn(newProject(1L, "小说"));
        when(chapterOutlineMapper.selectById(100L)).thenReturn(newChapterOutline(100L, 5, "大纲"));
        when(characterMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of());
        when(characterMapper.selectById(any())).thenReturn(null);
        when(chapterMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of());
        when(worldbuildingMapper.selectOne(any(LambdaQueryWrapper.class))).thenReturn(null);
        when(characterRelationshipMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of());

        when(materialContextRenderer.renderForChapter(10L)).thenReturn(null);

        ChapterGenContext ctx = loader.loadForChapter(10L, "");

        assertEquals("（本章暂无关联素材）", ctx.getMaterials());
    }

    // ============================================================
    // SPI L1/L2/L3 与 L4 共存
    // ============================================================

    @Test
    @DisplayName("loadForChapter L1/L2/L3/L4 完整返回（8000 token 预算全部分配）")
    void loadForChapter_fullContext() {
        NovelChapterDO chapter = newChapter(10L, 1L, 5, "第五章", 100L);
        when(chapterMapper.selectById(10L)).thenReturn(chapter);
        when(projectMapper.selectById(1L)).thenReturn(newProject(1L, "小说"));
        when(chapterOutlineMapper.selectById(100L)).thenReturn(newChapterOutline(100L, 5, "第五章大纲"));

        // SPI L1
        NovelCharacterDO ch = newCharacter(1L, "林萧");
        when(characterMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of(ch));

        // SPI L2
        NovelChapterDO prevChapter = newChapter(9L, 1L, 4, "第四章", 90L);
        prevChapter.setCurrentVersionId(900L);
        NovelChapterVersionDO prevVersion = new NovelChapterVersionDO();
        prevVersion.setContent("前章内容".repeat(200));
        when(chapterMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of(prevChapter));
        when(chapterVersionMapper.selectById(900L)).thenReturn(prevVersion);

        // SPI L3
        NovelWorldbuildingDO wb = new NovelWorldbuildingDO();
        wb.setSummary("世界观一句话");
        when(worldbuildingMapper.selectOne(any(LambdaQueryWrapper.class))).thenReturn(wb);

        NovelCharacterRelationshipDO rel = new NovelCharacterRelationshipDO();
        rel.setSourceCharacterId(1L);
        rel.setTargetCharacterId(2L);
        rel.setRelationType("对手");
        when(characterRelationshipMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of(rel));
        when(characterMapper.selectById(1L)).thenReturn(newCharacter(1L, "林萧"));
        when(characterMapper.selectById(2L)).thenReturn(newCharacter(2L, "对手"));

        // SPI L4
        when(materialContextRenderer.renderForChapter(10L)).thenReturn("### [角色] 林萧");

        // when
        ChapterGenContext ctx = loader.loadForChapter(10L, "用户输入");

        // then - 4 层 SPI 全部分配
        assertNotNull(ctx.getActiveCharacterProfiles(), "L1 角色");
        assertNotNull(ctx.getPreviousChapterSummaries(), "L2 摘要");
        assertNotNull(ctx.getPreviousChapterEnding(), "L2 末尾");
        assertNotNull(ctx.getMacroContext(), "L3 宏观");
        assertNotNull(ctx.getMaterials(), "L4 素材");
        assertEquals("### [角色] 林萧", ctx.getMaterials());
    }

    // ============================================================
    // loadForChapterOutline（细纲生成）暂未注入 L4
    // ============================================================

    @Test
    @DisplayName("loadForChapterOutline materials 字段为 null（细纲生成暂未接入 L4）")
    void loadForChapterOutline_materialsIsNull() {
        NovelChapterOutlineDO co = newChapterOutline(100L, 5, "细纲");
        co.setProjectId(1L);
        when(chapterOutlineMapper.selectById(100L)).thenReturn(co);
        when(projectMapper.selectById(1L)).thenReturn(newProject(1L, "小说"));
        when(characterMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of());
        when(worldbuildingMapper.selectOne(any(LambdaQueryWrapper.class))).thenReturn(null);
        when(characterRelationshipMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of());
        when(chapterOutlineMapper.selectOne(any(LambdaQueryWrapper.class))).thenReturn(null);

        ChapterGenContext ctx = loader.loadForChapterOutline(100L, "");

        // 细纲生成目前不注入 L4（细纲本身是给章节用的）
        assertNull(ctx.getMaterials());
        verify(materialContextRenderer, never()).renderForChapter(any());
    }

    // ============================================================
    // 写作禁令与 materials 共存
    // ============================================================

    @Test
    @DisplayName("loadForChapter writingProhibitions 与 materials 字段都正确注入")
    void loadForChapter_writingProhibitionsAndMaterials() {
        NovelChapterDO chapter = newChapter(10L, 1L, 5, "第五章", 100L);
        NovelChapterOutlineDO co = newChapterOutline(100L, 5, "第五章大纲");
        co.setCharactersMentioned("[1]");
        when(chapterMapper.selectById(10L)).thenReturn(chapter);
        when(projectMapper.selectById(1L)).thenReturn(newProject(1L, "小说"));
        when(chapterOutlineMapper.selectById(100L)).thenReturn(co);

        // 角色带写作禁令
        String profileJson = "{\"writingProhibitions\":[\"禁止内心独白\",\"禁止黑色幽默\"]}";
        NovelCharacterDO ch = newCharacter(1L, "林萧");
        ch.setCharacterProfile(profileJson);
        when(characterMapper.selectById(1L)).thenReturn(ch);
        when(chapterMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of());
        when(worldbuildingMapper.selectOne(any(LambdaQueryWrapper.class))).thenReturn(null);
        when(characterRelationshipMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of());

        when(materialContextRenderer.renderForChapter(10L)).thenReturn("### L4 content");

        ChapterGenContext ctx = loader.loadForChapter(10L, "");

        // 写作禁令合并
        assertTrue(ctx.getWritingProhibitions().contains("禁止内心独白"));
        assertTrue(ctx.getWritingProhibitions().contains("禁止黑色幽默"));
        assertEquals(2, ctx.getProhibitionCount());

        // 素材 L4
        assertEquals("### L4 content", ctx.getMaterials());
    }

    // ============================================================
    // 章节不存在
    // ============================================================

    @Test
    @DisplayName("loadForChapter 章节不存在抛 IllegalArgumentException")
    void loadForChapter_chapterNotFound_throws() {
        when(chapterMapper.selectById(99L)).thenReturn(null);

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
            () -> loader.loadForChapter(99L, ""));
        assertTrue(ex.getMessage().contains("99"));
    }

    // ============================================================
    // 辅助构造
    // ============================================================

    private NovelChapterDO newChapter(Long id, Long projectId, int chapterNo, String title, Long chapterOutlineId) {
        NovelChapterDO c = new NovelChapterDO();
        c.setId(id);
        c.setProjectId(projectId);
        c.setChapterNo(chapterNo);
        c.setTitle(title);
        c.setChapterOutlineId(chapterOutlineId);
        return c;
    }

    private NovelChapterOutlineDO newChapterOutline(Long id, int chapterNo, String title) {
        NovelChapterOutlineDO co = new NovelChapterOutlineDO();
        co.setId(id);
        co.setProjectId(1L);
        co.setChapterNo(chapterNo);
        co.setTitle(title);
        co.setWordCountTarget(3000);
        return co;
    }

    private NovelProjectDO newProject(Long id, String title) {
        NovelProjectDO p = new NovelProjectDO();
        p.setId(id);
        p.setTitle(title);
        p.setGenre("奇幻");
        return p;
    }

    private NovelCharacterDO newCharacter(Long id, String name) {
        NovelCharacterDO c = new NovelCharacterDO();
        c.setId(id);
        c.setName(name);
        c.setProjectId(1L);
        return c;
    }
}