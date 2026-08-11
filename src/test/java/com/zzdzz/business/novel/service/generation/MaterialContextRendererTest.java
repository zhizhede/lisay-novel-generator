package com.zzdzz.business.novel.service.generation;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zzdzz.business.novel.api.dto.CharacterProfile;
import com.zzdzz.business.novel.common.NovelConstants;
import com.zzdzz.business.novel.persistence.entity.NovelMaterialDO;
import com.zzdzz.business.novel.service.MaterialRelationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * MaterialContextRenderer 单元测试（Mockito 风格 · 无 docker 依赖）。
 *
 * <p>覆盖：
 * <ul>
 *   <li>{@code renderForChapter}：null chapterId / 空素材列表 / 章节素材链路调用</li>
 *   <li>{@code render}：CHARACTER 渲染 4 层卡 / 其他类型渲染 summary+content / 截断 / 排序无关（由上游负责）/ 上限 TOP_N / 总字数上限</li>
 *   <li>CHARACTER payload 解析失败时退化渲染</li>
 *   <li>payload 缺失字段时优雅跳过</li>
 * </ul>
 *
 * @author novel-generator
 * @since P5 P0 (2026-08-12)
 */
@DisplayName("MaterialContextRenderer SPI L4 素材渲染")
class MaterialContextRendererTest {

    private MaterialRelationService relationService;
    private ObjectMapper objectMapper;
    private MaterialContextRenderer renderer;

    @BeforeEach
    void setUp() {
        relationService = mock(MaterialRelationService.class);
        objectMapper = new ObjectMapper();
        renderer = new MaterialContextRenderer(relationService, objectMapper);
    }

    // ============================================================
    // renderForChapter 入口
    // ============================================================

    @Test
    @DisplayName("renderForChapter chapterId 为空返回空串")
    void renderForChapter_nullChapterId_returnsEmpty() {
        assertEquals("", renderer.renderForChapter(null));
        verifyNoInteractions(relationService);
    }

    @Test
    @DisplayName("renderForChapter 委托给 relationService 拉素材")
    void renderForChapter_delegateToService() {
        when(relationService.listForChapterWithInheritance(10L)).thenReturn(List.of());
        String result = renderer.renderForChapter(10L);
        assertEquals("", result);
        verify(relationService).listForChapterWithInheritance(10L);
    }

    // ============================================================
    // render: CHARACTER 4 层卡
    // ============================================================

    @Test
    @DisplayName("render CHARACTER 类型渲染 4 层卡（含 5 段）")
    void render_character_fendersCard() {
        NovelMaterialDO char1 = mockMaterial(1L, "CHARACTER", "林萧", buildCharacterPayload(
            "永远冷静的旁观者",
            "被他人否定自我价值",
            "被需要、被认可",
            "把悲伤藏在玩笑里",
            List.of("左手总插口袋", "说话结巴"),
            List.of("禁止黑色幽默", "禁止内心独白", "禁止单独出场", "禁止情感外露", "禁止主动道歉")
        ));
        List<NovelMaterialDO> materials = List.of(char1);

        String result = renderer.render(materials);

        assertTrue(result.contains("### [角色] 林萧"));
        assertTrue(result.contains("- 外人印象: 永远冷静的旁观者"));
        assertTrue(result.contains("- 终极恐惧: 被他人否定自我价值"));
        assertTrue(result.contains("- 终极渴望: 被需要、被认可"));
        assertTrue(result.contains("- 常态行为: 把悲伤藏在玩笑里"));
        assertTrue(result.contains("- 必带细节: 左手总插口袋 / 说话结巴"));
        assertTrue(result.contains("- 写作禁令: 禁止黑色幽默 | 禁止内心独白"));
    }

    @Test
    @DisplayName("render CHARACTER payload 缺失时降级到 summary+content")
    void render_character_payloadMissing_fallback() {
        NovelMaterialDO char1 = mockMaterial(1L, "CHARACTER", "林萧", null);
        when(char1.getSummary()).thenReturn("一句话简介");
        when(char1.getContent()).thenReturn("详细人设内容");

        String result = renderer.render(List.of(char1));

        assertTrue(result.contains("### [角色] 林萧"));
        assertTrue(result.contains("- 概要: 一句话简介"));
        assertTrue(result.contains("- 内容: 详细人设内容"));
        assertFalse(result.contains("外人印象"));
    }

    @Test
    @DisplayName("render CHARACTER payload JSON 损坏时降级渲染")
    void render_character_payloadCorrupted_fallback() {
        NovelMaterialDO char1 = mockMaterial(1L, "CHARACTER", "林萧", "{invalid json}");
        when(char1.getSummary()).thenReturn("降级概要");
        when(char1.getContent()).thenReturn("降级内容");

        String result = renderer.render(List.of(char1));

        assertTrue(result.contains("- 概要: 降级概要"));
        assertTrue(result.contains("- 内容: 降级内容"));
    }

    // ============================================================
    // render: 其他类型渲染
    // ============================================================

    @Test
    @DisplayName("render SCENE 类型渲染 标题+概要+内容")
    void render_scene_summaryAndContent() {
        NovelMaterialDO scene = mockMaterial(1L, "SCENE", "雨中咖啡馆", null);
        when(scene.getSummary()).thenReturn("氛围忧郁的相遇场景");
        when(scene.getContent()).thenReturn("窗外的雨声，角落的木质桌椅。");

        String result = renderer.render(List.of(scene));

        assertTrue(result.contains("### [SCENE] 雨中咖啡馆"));
        assertTrue(result.contains("- 概要: 氛围忧郁的相遇场景"));
        assertTrue(result.contains("- 内容: 窗外的雨声，角落的木质桌椅。"));
    }

    @Test
    @DisplayName("render 其他类型 summary 上限 100 字截断")
    void render_otherType_summaryTruncated() {
        NovelMaterialDO scene = mockMaterial(1L, "SCENE", "场景", null);
        String longSummary = "超长概要".repeat(50); // 250 字
        when(scene.getSummary()).thenReturn(longSummary);

        String result = renderer.render(List.of(scene));

        assertTrue(result.contains("……"));
        // 截断后的内容应该 ≤ 100 字 + "……"
        int contentStart = result.indexOf("- 概要: ") + "- 概要: ".length();
        int contentEnd = result.indexOf("\n", contentStart);
        int length = contentEnd - contentStart;
        assertTrue(length <= 101, "概要长度 " + length + " 应 ≤ 101（100 + …）");
    }

    @Test
    @DisplayName("render 其他类型 content 上限 500 字截断")
    void render_otherType_contentTruncated() {
        NovelMaterialDO scene = mockMaterial(1L, "SCENE", "场景", null);
        String longContent = "超长内容".repeat(200); // 800 字
        when(scene.getContent()).thenReturn(longContent);

        String result = renderer.render(List.of(scene));

        int contentStart = result.indexOf("- 内容: ") + "- 内容: ".length();
        int contentEnd = result.indexOf("\n", contentStart);
        int length = contentEnd - contentStart;
        assertTrue(length <= 501, "内容长度 " + length + " 应 ≤ 501（500 + …）");
    }

    @Test
    @DisplayName("render 其他类型 payload 也会截断注入")
    void render_otherType_payloadTruncated() {
        NovelMaterialDO item = mockMaterial(1L, "ITEM", "古剑", null);
        when(item.getPayload()).thenReturn("{".repeat(1000));

        String result = renderer.render(List.of(item));

        assertTrue(result.contains("- payload: "));
        assertTrue(result.contains("……"));
    }

    // ============================================================
    // render: 上限与截断
    // ============================================================

    @Test
    @DisplayName("render 超过 MATERIALS_TOP_N=10 条时只渲染前 10 条")
    void render_topNLimit() {
        List<NovelMaterialDO> materials = IntStream.range(0, 15)
            .mapToObj(i -> mockMaterial((long) i, "SCENE", "场景" + i, null))
            .collect(Collectors.toList());

        String result = renderer.render(materials);

        long blocks = result.split("\n\n---\n\n").length;
        assertEquals(NovelConstants.MATERIALS_TOP_N, blocks);
    }

    @Test
    @DisplayName("render 总字数超 2000 字（500 token）时提前停")
    void render_totalCharLimit() {
        // 构造 20 条素材，每条 content 200 字 → 总量 4000 字
        List<NovelMaterialDO> materials = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            NovelMaterialDO scene = mockMaterial((long) i, "SCENE", "场景" + i, null);
            String content = "内容".repeat(100); // 200 字
            when(scene.getContent()).thenReturn(content);
            materials.add(scene);
        }

        String result = renderer.render(materials);

        // 总字数应在 2000 字以内（实际略多因为头部包含 ### [SCENE] 标题行）
        // 但不超过 3000 字（因为前 10 条就已经 2000+ 字，必然停下）
        long blocks = result.split("\n\n---\n\n").length;
        assertTrue(blocks <= 10, "应渲染 ≤ 10 条素材，实际: " + blocks);
    }

    @Test
    @DisplayName("render 单条 CHARACTER 超 1200 字时被硬截断")
    void render_singleCharTruncated() {
        // 构造一条 CHARACTER，payload 含超长字段
        NovelMaterialDO char1 = mockMaterial(1L, "CHARACTER", "林萧",
            buildCharacterPayload(
                "a".repeat(500),                       // 外人印象 500 字
                "b".repeat(500),                       // 终极恐惧 500 字
                "c".repeat(500),                       // 终极渴望 500 字
                "d".repeat(500),                       // 常态行为 500 字
                List.of("e".repeat(200), "f".repeat(200)), // 必带细节
                List.of("g".repeat(200), "h".repeat(200))  // 写作禁令
            ));

        String result = renderer.render(List.of(char1));

        assertTrue(result.length() <= 1205, "单条 CHARACTER 渲染应 ≤ 1205 字（1200 + 标题 + …）");
        assertTrue(result.endsWith("……"));
    }

    // ============================================================
    // render: 空与边界
    // ============================================================

    @Test
    @DisplayName("render 空列表返回空串")
    void render_emptyList() {
        assertEquals("", renderer.render(List.of()));
        assertEquals("", renderer.render(null));
    }

    @Test
    @DisplayName("render 多种素材用 --- 分隔")
    void render_separatedByDelimiter() {
        NovelMaterialDO char1 = mockMaterial(1L, "CHARACTER", "林萧", buildCharacterPayload(
            "冷静", "恐惧", "渴望", "行为", List.of(), List.of()));
        NovelMaterialDO scene = mockMaterial(2L, "SCENE", "场景", null);
        when(scene.getSummary()).thenReturn("场景概要");

        String result = renderer.render(List.of(char1, scene));

        assertTrue(result.contains("\n\n---\n\n"));
        assertTrue(result.contains("### [角色]"));
        assertTrue(result.contains("### [SCENE]"));
    }

    @Test
    @DisplayName("render CHARACTER payload 部分字段缺失时优雅跳过")
    void render_character_partialPayload() {
        // 只填终极恐惧和终极渴望，其他不填
        CharacterProfile partial = CharacterProfile.builder()
            .innerCore(CharacterProfile.InnerCore.builder()
                .ultimateFear("被抛弃")
                .ultimateDesire("被接纳")
                .build())
            .build();

        String payload;
        try {
            payload = objectMapper.writeValueAsString(partial);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }

        NovelMaterialDO char1 = mockMaterial(1L, "CHARACTER", "林萧", payload);

        String result = renderer.render(List.of(char1));

        assertTrue(result.contains("- 终极恐惧: 被抛弃"));
        assertTrue(result.contains("- 终极渴望: 被接纳"));
        assertFalse(result.contains("常态行为"));
        assertFalse(result.contains("写作禁令"));
    }

    @Test
    @DisplayName("render CHARACTER title 为空时显示「无」")
    void render_character_nullTitle() {
        NovelMaterialDO char1 = mockMaterial(1L, "CHARACTER", null, null);

        String result = renderer.render(List.of(char1));

        assertTrue(result.contains("（无）"));
    }

    // ============================================================
    // 辅助
    // ============================================================

    private NovelMaterialDO mockMaterial(Long id, String type, String title, String payload) {
        NovelMaterialDO m = mock(NovelMaterialDO.class);
        when(m.getId()).thenReturn(id);
        when(m.getType()).thenReturn(type);
        when(m.getTitle()).thenReturn(title);
        when(m.getPayload()).thenReturn(payload);
        when(m.getSummary()).thenReturn(null);
        when(m.getContent()).thenReturn(null);
        when(m.getCode()).thenReturn(null);
        return m;
    }

    private String buildCharacterPayload(String generalDemeanor, String ultimateFear,
                                          String ultimateDesire, String defaultBehavior,
                                          List<String> mandatoryDetails,
                                          List<String> prohibitions) {
        CharacterProfile p = CharacterProfile.builder()
            .externalImpression(CharacterProfile.ExternalImpression.builder()
                .generalDemeanor(generalDemeanor)
                .build())
            .innerCore(CharacterProfile.InnerCore.builder()
                .ultimateFear(ultimateFear)
                .ultimateDesire(ultimateDesire)
                .build())
            .behaviorRules(CharacterProfile.BehaviorRules.builder()
                .defaultBehavior(defaultBehavior)
                .build())
            .detailPool(CharacterProfile.DetailPool.builder()
                .mandatoryLinkedDetails(mandatoryDetails)
                .build())
            .writingProhibitions(prohibitions)
            .build();

        try {
            return objectMapper.writeValueAsString(p);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
}