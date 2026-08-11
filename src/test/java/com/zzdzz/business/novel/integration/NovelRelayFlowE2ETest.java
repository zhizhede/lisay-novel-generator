package com.zzdzz.business.novel.integration;

import com.zzdzz.business.novel.common.NovelConstants;
import com.zzdzz.business.novel.persistence.entity.MaterialRelationDO;
import com.zzdzz.business.novel.persistence.entity.NovelMaterialDO;
import com.zzdzz.business.novel.persistence.mapper.MaterialRelationMapper;
import com.zzdzz.business.novel.service.MaterialRelationService;
import com.zzdzz.business.novel.service.generation.ChapterGenContextLoader;
import com.zzdzz.business.novel.service.generation.MaterialContextRenderer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.jdbc.Sql;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 小说接力式生成链路端到端测试 —— <b>真数据真 DB + 真 Service</b>（P5 P0）。
 *
 * <p>使用真实 PostgreSQL + 真实 {@link MaterialRelationService} +
 * 真实 {@link MaterialContextRenderer} + 真实 {@link ChapterGenContextLoader}。
 *
 * <p>验证核心 P0 交付：
 * <ul>
 *   <li><b>自动挂载</b>：大纲生成完成后 {@code attachAllByProject} 写入 material_relation</li>
 *   <li><b>继承链查询</b>：章节素材拉取自动沿 outline → chapter_outline → chapter 继承</li>
 *   <li><b>SPI L4 渲染</b>：CHARACTER 渲染 4 层结构卡</li>
 *   <li><b>类型优先级排序</b>：CHARACTER > SCENE > FORESHADOW</li>
 *   <li><b>手动挂载 + 解挂</b>：attach / detach 链路完整</li>
 *   <li><b>预算控制</b>：渲染总字数 ≤ 2000 字（500 token）</li>
 * </ul>
 *
 * <p>不在测试范围：SSE 流式生成（已由 {@code StreamedGenerationService} 单测覆盖）。
 *
 * @author novel-generator
 * @since P5 P0 (2026-08-12)
 */
@SpringBootTest
@ActiveProfiles("test")
@Sql(scripts = "/sql/setup-relay-flow-e2e.sql",
     executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
@Sql(scripts = "/sql/cleanup-relay-flow-e2e.sql",
     executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD)
@DisplayName("NovelRelayFlow 接力式生成链路 E2E")
class NovelRelayFlowE2ETest {

    // fixture 固定 ID（避免 BIGSERIAL 不确定）
    private static final Long PROJECT_ID = 9999L;
    private static final Long OUTLINE_ID = 8001L;
    private static final Long CHAPTER_OUTLINE_ID = 7001L;
    private static final Long CHAPTER_ID = 6001L;
    private static final Long CHAR_MATERIAL_ID = 9001L;
    private static final Long SCENE_MATERIAL_ID = 9002L;
    private static final Long FORESHADOW_MATERIAL_ID = 9003L;

    @Autowired private MaterialRelationService relationService;
    @Autowired private MaterialContextRenderer renderer;
    @Autowired private ChapterGenContextLoader loader;
    @Autowired private MaterialRelationMapper relationMapper;

    // ============================================================
    // 自动挂载
    // ============================================================

    @Test
    @DisplayName("attachAllByProject 写入 3 条 material_relation（1 项目 × 3 素材）")
    void shouldAttachAllMaterialsToOutline() {
        relationService.attachAllByProject(PROJECT_ID,
            NovelConstants.TARGET_TYPE_OUTLINE, OUTLINE_ID);

        List<MaterialRelationDO> relations = relationMapper.selectList(
            new com.baomidou.mybatisplus.core.conditions.query.QueryWrapper<MaterialRelationDO>()
                .eq("target_type", "OUTLINE")
                .eq("target_id", OUTLINE_ID));

        assertThat(relations).hasSize(3);
        assertThat(relations.stream().map(MaterialRelationDO::getMaterialId).toList())
            .containsExactlyInAnyOrder(CHAR_MATERIAL_ID, SCENE_MATERIAL_ID, FORESHADOW_MATERIAL_ID);
        assertThat(relations.stream().map(MaterialRelationDO::getSourceType).toList())
            .containsOnly(NovelConstants.SOURCE_TYPE_GENERATED);
        assertThat(relations.stream().map(MaterialRelationDO::getRole).toList())
            .containsOnly(NovelConstants.RELATION_ROLE_REFERENCE);
    }

    @Test
    @DisplayName("attachAllByProject 幂等：第二次调用先删旧再插新（不会重复挂载）")
    void shouldAttachAllIdempotent() {
        relationService.attachAllByProject(PROJECT_ID,
            NovelConstants.TARGET_TYPE_OUTLINE, OUTLINE_ID);
        relationService.attachAllByProject(PROJECT_ID,
            NovelConstants.TARGET_TYPE_OUTLINE, OUTLINE_ID);

        List<MaterialRelationDO> relations = relationMapper.selectList(
            new com.baomidou.mybatisplus.core.conditions.query.QueryWrapper<MaterialRelationDO>()
                .eq("target_type", "OUTLINE")
                .eq("target_id", OUTLINE_ID));

        assertThat(relations).hasSize(3);
    }

    @Test
    @DisplayName("attachAllByProject 章节类型自动挂载后，沿继承链可查到全部素材")
    void shouldAttachAndInherit() {
        relationService.attachAllByProject(PROJECT_ID,
            NovelConstants.TARGET_TYPE_OUTLINE, OUTLINE_ID);
        relationService.attachAllByProject(PROJECT_ID,
            NovelConstants.TARGET_TYPE_CHAPTER_OUTLINE, CHAPTER_OUTLINE_ID);
        relationService.attachAllByProject(PROJECT_ID,
            NovelConstants.TARGET_TYPE_CHAPTER, CHAPTER_ID);

        List<NovelMaterialDO> chapterMaterials =
            relationService.listForChapterWithInheritance(CHAPTER_ID);

        assertThat(chapterMaterials).hasSize(3);
    }

    // ============================================================
    // SPI L4 渲染
    // ============================================================

    @Test
    @DisplayName("renderer.renderForChapter 渲染 CHARACTER 4 层结构卡")
    void shouldRenderCharacterCard() {
        relationService.attachAllByProject(PROJECT_ID,
            NovelConstants.TARGET_TYPE_OUTLINE, OUTLINE_ID);

        String rendered = renderer.renderForChapter(CHAPTER_ID);

        assertThat(rendered).contains("### [角色] 林萧");
        assertThat(rendered).contains("- 外人印象: 永远冷静的旁观者");
        assertThat(rendered).contains("- 终极恐惧: 被否定自我价值");
        assertThat(rendered).contains("- 终极渴望: 被毫无保留认可");
        assertThat(rendered).contains("- 常态行为: 先观察再回应");
        assertThat(rendered).contains("- 必带细节: 左手总插口袋 / 说话结巴");
        assertThat(rendered).contains("- 写作禁令: 禁止一次性彻底放下 | 禁止彻底黑化");
    }

    @Test
    @DisplayName("renderer.renderForChapter 混合类型时按优先级排序（CHARACTER > SCENE > FORESHADOW）")
    void shouldSortByMaterialTypePriority() {
        relationService.attachAllByProject(PROJECT_ID,
            NovelConstants.TARGET_TYPE_OUTLINE, OUTLINE_ID);

        String rendered = renderer.renderForChapter(CHAPTER_ID);

        int charIdx = rendered.indexOf("### [角色]");
        int sceneIdx = rendered.indexOf("### [SCENE]");
        int foreIdx = rendered.indexOf("### [FORESHADOW]");

        assertThat(charIdx).isLessThan(sceneIdx);
        assertThat(sceneIdx).isLessThan(foreIdx);
    }

    @Test
    @DisplayName("renderer.renderForChapter 无素材挂载时返回空字符串")
    void shouldReturnEmptyWhenNoMaterialsAttached() {
        // fixture 已有素材但没挂载
        String rendered = renderer.renderForChapter(CHAPTER_ID);

        // 没挂载 → 继承链查不到 → 渲染空
        assertThat(rendered).isEmpty();
    }

    // ============================================================
    // 写作禁令合并
    // ============================================================

    @Test
    @DisplayName("loader.loadForChapter 注入 SPI L4 materials 字段（来自素材 CHARACTER）")
    void shouldInjectMaterialsToContext() {
        relationService.attachAllByProject(PROJECT_ID,
            NovelConstants.TARGET_TYPE_OUTLINE, OUTLINE_ID);

        var ctx = loader.loadForChapter(CHAPTER_ID, "");

        // SPI L4 materials 字段已注入（CHARACTER 渲染 4 层卡 + SCENE/FORESHADOW 摘要）
        assertThat(ctx.getMaterials()).isNotBlank();
        assertThat(ctx.getMaterials()).contains("### [角色] 林萧");
        assertThat(ctx.getMaterials()).contains("### [SCENE] 雨中咖啡馆");
        assertThat(ctx.getMaterials()).contains("### [FORESHADOW] 神秘信件");
    }

    // ============================================================
    // 沿继承链查询
    // ============================================================

    @Test
    @DisplayName("listForChapterWithInheritance 章节关联素材沿继承链查询（双层）")
    void shouldQueryMaterialsViaInheritance() {
        relationService.attachAllByProject(PROJECT_ID,
            NovelConstants.TARGET_TYPE_OUTLINE, OUTLINE_ID);

        List<NovelMaterialDO> materials =
            relationService.listForChapterWithInheritance(CHAPTER_ID);

        // 章节通过 chapter_outline_id → outline_id 继承到大纲挂的全部素材
        assertThat(materials).hasSize(3);
    }

    @Test
    @DisplayName("listForChapterWithInheritance 章节直接挂载 + 继承挂载去重保序")
    void shouldDedupDirectAndInherited() {
        relationService.attachAllByProject(PROJECT_ID,
            NovelConstants.TARGET_TYPE_OUTLINE, OUTLINE_ID);
        relationService.attachAllByProject(PROJECT_ID,
            NovelConstants.TARGET_TYPE_CHAPTER_OUTLINE, CHAPTER_OUTLINE_ID);
        relationService.attachAllByProject(PROJECT_ID,
            NovelConstants.TARGET_TYPE_CHAPTER, CHAPTER_ID);

        List<NovelMaterialDO> materials =
            relationService.listForChapterWithInheritance(CHAPTER_ID);

        // 全部挂载点都挂同一批素材 → 去重后仍是 3 条
        assertThat(materials).hasSize(3);
    }

    // ============================================================
    // 手动挂载 + 解挂
    // ============================================================

    @Test
    @DisplayName("手动挂载 attach + 解挂 detach 链路完整")
    void shouldManualAttachAndDetach() {
        Long relId = relationService.attach(
            CHAR_MATERIAL_ID,
            NovelConstants.TARGET_TYPE_OUTLINE,
            OUTLINE_ID,
            NovelConstants.RELATION_ROLE_REFERENCE);

        assertThat(relId).isNotNull();

        MaterialRelationDO rel = relationMapper.selectById(relId);
        assertThat(rel).isNotNull();
        assertThat(rel.getSourceType()).isEqualTo(NovelConstants.SOURCE_TYPE_MANUAL);

        relationService.detach(relId);

        MaterialRelationDO deleted = relationMapper.selectById(relId);
        assertThat(deleted).isNull();
    }

    // ============================================================
    // 渲染预算控制
    // ============================================================

    @Test
    @DisplayName("renderer.renderForChapter 总字数受 SPI L4 预算控制（≤ 2000 字 ≈ 500 token）")
    void shouldControlTotalBudget() {
        relationService.attachAllByProject(PROJECT_ID,
            NovelConstants.TARGET_TYPE_OUTLINE, OUTLINE_ID);

        String rendered = renderer.renderForChapter(CHAPTER_ID);

        // 3 条素材渲染总长应在 2000 字以内
        assertThat(rendered.length()).isLessThanOrEqualTo(2000);
        assertThat(rendered.length()).isGreaterThan(200);
    }
}