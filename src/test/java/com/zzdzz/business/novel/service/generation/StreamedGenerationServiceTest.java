package com.zzdzz.business.novel.service.generation;

import com.zzdzz.ai.skill.engine.SkillEngine;
import com.zzdzz.ai.skill.engine.SkillStreamObserver;
import com.zzdzz.ai.skill.model.SkillRequest;
import com.zzdzz.business.novel.api.dto.GenerationStreamReq;
import com.zzdzz.business.novel.persistence.entity.NovelChapterDO;
import com.zzdzz.business.novel.persistence.entity.NovelChapterOutlineDO;
import com.zzdzz.business.novel.persistence.entity.NovelChapterVersionDO;
import com.zzdzz.business.novel.persistence.entity.NovelMaterialDO;
import com.zzdzz.business.novel.persistence.entity.NovelOutlineDO;
import com.zzdzz.business.novel.persistence.mapper.NovelChapterMapper;
import com.zzdzz.business.novel.persistence.mapper.NovelChapterOutlineMapper;
import com.zzdzz.business.novel.persistence.mapper.NovelChapterVersionMapper;
import com.zzdzz.business.novel.persistence.mapper.NovelMaterialMapper;
import com.zzdzz.business.novel.persistence.mapper.NovelOutlineMapper;
import com.zzdzz.business.novel.service.MaterialRelationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * StreamedGenerationService 业务测试（P4 D-14 / D-16）。
 *
 * <h3>覆盖目标</h3>
 * <ul>
 *   <li>4 种 kind（chapter / chapter-outline / outline / material）的状态机推进</li>
 *   <li>4 种 kind 的落库：chapter 多版本语义 / 其它 status 推到 2</li>
 *   <li>resume 模式：prompt continuation（userInput 末尾追加续写指令）</li>
 *   <li>resume 模式：落库 content = priorAccumulated + finalContent</li>
 *   <li>resume 模式：meta.resumed = true</li>
 *   <li>verifyResumeToken：同 input 同样 token / 不同 input 不同 token</li>
 * </ul>
 *
 * <h3>测试策略</h3>
 * 纯 Mockito 单测（不启动 Spring 容器）。所有 5 个 Mapper + SkillEngine mock。
 * 让 mock 的 SkillEngine.invokeStreamed 同步触发 observer.onComplete，模拟完整流式。
 *
 * @author novel-generator
 * @since P4 D-14
 */
@DisplayName("StreamedGenerationService 流式业务 + 断点续传")
class StreamedGenerationServiceTest {

    private SkillEngine skillEngine;
    private NovelChapterMapper chapterMapper;
    private NovelChapterVersionMapper chapterVersionMapper;
    private NovelChapterOutlineMapper chapterOutlineMapper;
    private NovelOutlineMapper outlineMapper;
    private NovelMaterialMapper materialMapper;
    private MaterialRelationService materialRelationService;
    private StreamedGenerationService service;

    @BeforeEach
    void setup() {
        skillEngine = mock(SkillEngine.class);
        chapterMapper = mock(NovelChapterMapper.class);
        chapterVersionMapper = mock(NovelChapterVersionMapper.class);
        chapterOutlineMapper = mock(NovelChapterOutlineMapper.class);
        outlineMapper = mock(NovelOutlineMapper.class);
        materialMapper = mock(NovelMaterialMapper.class);
        // P5 P0：onComplete 里调 materialRelationService.attachAllByProject(...)；
        // 测试必须注入 mock，否则 NPE → 走 catch → 多调一次 markFailed（updateById 计数 +1）。
        materialRelationService = mock(MaterialRelationService.class);

        service = new StreamedGenerationService(skillEngine);
        // 用反射注入 @Autowired @Lazy mapper 字段（构造器只接受 skillEngine）
        injectField("chapterMapper", chapterMapper);
        injectField("chapterVersionMapper", chapterVersionMapper);
        injectField("chapterOutlineMapper", chapterOutlineMapper);
        injectField("outlineMapper", outlineMapper);
        injectField("materialMapper", materialMapper);
        injectField("materialRelationService", materialRelationService);

        // 默认 mock：SkillEngine.invokeStreamed 同步触发 onComplete
        doAnswer(inv -> {
            SkillRequest req = inv.getArgument(0);
            SkillStreamObserver obs = inv.getArgument(1);
            // 模拟 LLM 完整响应
            String finalContent = "LLM 完整响应 - skill=" + req.getSkillCode() + " userInput.length=" + req.getUserInput().length();
            obs.onComplete(finalContent, 100, 50);
            return null;
        }).when(skillEngine).invokeStreamed(any(SkillRequest.class), any(SkillStreamObserver.class));
    }

    private void injectField(String name, Object value) {
        try {
            java.lang.reflect.Field f = StreamedGenerationService.class.getDeclaredField(name);
            f.setAccessible(true);
            f.set(service, value);
        } catch (Exception e) {
            throw new RuntimeException("injectField failed: " + name, e);
        }
    }

    // ─────────────────────────────────────────────────────────────
    // 4 种 kind 流式生成
    // ─────────────────────────────────────────────────────────────

    @Test
    @DisplayName("chapter 流式：状态 0→1→2 + 落库 chapter_version + chapter.content 快照")
    void chapterStreamedSucceeds() {
        NovelChapterDO chapter = new NovelChapterDO();
        chapter.setId(100L);
        chapter.setStatus((short) 0);
        when(chapterMapper.selectById(100L)).thenReturn(chapter);

        GenerationStreamReq req = GenerationStreamReq.builder()
                .kind("chapter").targetId(100L).skillCode("novel.chapter").userInput("主题").build();
        SseEmitter emitter = service.generate(req);

        // 验证：selectById + updateById（先推 1，再推 2）+ insert version + update chapter
        verify(chapterMapper, times(1)).selectById(100L);
        verify(chapterMapper, times(2)).updateById(any(NovelChapterDO.class));
        verify(chapterVersionMapper, times(1)).insert(any(NovelChapterVersionDO.class));
        // 第二次 updateById 时 status 应该是 2
        ArgumentCaptor<NovelChapterDO> captor = ArgumentCaptor.forClass(NovelChapterDO.class);
        verify(chapterMapper, times(2)).updateById(captor.capture());
        NovelChapterDO lastUpdate = captor.getAllValues().get(1);
        assertThat(lastUpdate.getStatus()).isEqualTo((short) 2);
        assertThat(lastUpdate.getContent()).isNotBlank();
    }

    @Test
    @DisplayName("chapter-outline 流式：状态 0→1→2 + summary 字段写入")
    void chapterOutlineStreamedSucceeds() {
        NovelChapterOutlineDO outline = new NovelChapterOutlineDO();
        outline.setId(200L);
        outline.setStatus((short) 0);
        when(chapterOutlineMapper.selectById(200L)).thenReturn(outline);

        GenerationStreamReq req = GenerationStreamReq.builder()
                .kind("chapter-outline").targetId(200L).skillCode("novel.co").userInput("x").build();
        SseEmitter emitter = service.generate(req);

        verify(chapterOutlineMapper, times(1)).selectById(200L);
        verify(chapterOutlineMapper, times(2)).updateById(any(NovelChapterOutlineDO.class));
        ArgumentCaptor<NovelChapterOutlineDO> captor = ArgumentCaptor.forClass(NovelChapterOutlineDO.class);
        verify(chapterOutlineMapper, times(2)).updateById(captor.capture());
        NovelChapterOutlineDO lastUpdate = captor.getAllValues().get(1);
        assertThat(lastUpdate.getStatus()).isEqualTo((short) 2);
    }

    @Test
    @DisplayName("outline 流式：状态 0→1→2 + summary 字段写入")
    void outlineStreamedSucceeds() {
        NovelOutlineDO outline = new NovelOutlineDO();
        outline.setId(300L);
        outline.setStatus((short) 0);
        when(outlineMapper.selectById(300L)).thenReturn(outline);

        GenerationStreamReq req = GenerationStreamReq.builder()
                .kind("outline").targetId(300L).skillCode("novel.outline").userInput("x").build();
        SseEmitter emitter = service.generate(req);

        verify(outlineMapper, times(1)).selectById(300L);
        verify(outlineMapper, times(2)).updateById(any(NovelOutlineDO.class));
        ArgumentCaptor<NovelOutlineDO> captor = ArgumentCaptor.forClass(NovelOutlineDO.class);
        verify(outlineMapper, times(2)).updateById(captor.capture());
        NovelOutlineDO lastUpdate = captor.getAllValues().get(1);
        assertThat(lastUpdate.getStatus()).isEqualTo((short) 2);
    }

    @Test
    @DisplayName("material 流式：新建行 + status 1→2 + content 写入")
    void materialStreamedSucceeds() {
        // material 流式是新建（targetId 当作 projectId 关联）
        when(materialMapper.insert(any(NovelMaterialDO.class))).thenAnswer(inv -> {
            NovelMaterialDO m = inv.getArgument(0);
            m.setId(999L);
            return 1;
        });

        GenerationStreamReq req = GenerationStreamReq.builder()
                .kind("material").targetId(50L).skillCode("novel.material")
                .userInput("素材主题").extra(Map.of("category", "setting")).build();
        SseEmitter emitter = service.generate(req);

        verify(materialMapper, times(1)).insert(any(NovelMaterialDO.class));
        // update 至少 2 次（status=1 推送 + 完成后 status=2）
        verify(materialMapper, times(2)).updateById(any(NovelMaterialDO.class));
        ArgumentCaptor<NovelMaterialDO> captor = ArgumentCaptor.forClass(NovelMaterialDO.class);
        verify(materialMapper, times(2)).updateById(captor.capture());
        NovelMaterialDO lastUpdate = captor.getAllValues().get(1);
        assertThat(lastUpdate.getStatus()).isEqualTo((short) 2);
        assertThat(lastUpdate.getContent()).isNotBlank();
    }

    // ─────────────────────────────────────────────────────────────
    // resume 模式
    // ─────────────────────────────────────────────────────────────

    @Test
    @DisplayName("chapter resume：prompt 追加续写指令 + 落库 content 包含 priorAccumulated")
    void chapterResumeMergesContent() {
        NovelChapterDO chapter = new NovelChapterDO();
        chapter.setId(100L);
        chapter.setStatus((short) 5); // 模拟中断后 status=5 (FAILED)
        when(chapterMapper.selectById(100L)).thenReturn(chapter);

        String priorContent = "前文已生成：第一章标题《觉醒》...";
        GenerationStreamReq req = GenerationStreamReq.builder()
                .kind("chapter").targetId(100L).skillCode("novel.chapter")
                .userInput("主题：觉醒")
                .accumulated(priorContent)
                .resumeToken("token-xxx")
                .build();

        service.generate(req); // 走 resume 分支

        // 1) SkillRequest.userInput 应包含"续写指令"提示
        ArgumentCaptor<SkillRequest> skillCaptor = ArgumentCaptor.forClass(SkillRequest.class);
        verify(skillEngine, times(1)).invokeStreamed(skillCaptor.capture(), any());
        SkillRequest sentSkillReq = skillCaptor.getValue();
        assertThat(sentSkillReq.getUserInput())
                .as("userInput 应包含续写指令")
                .contains("[续写指令 / Resume]")
                .contains("请从该位置继续生成后续部分")
                .contains(priorContent.length() > 800
                        ? priorContent.substring(priorContent.length() - 800)
                        : priorContent);
        // 2) 落库 content 包含 priorContent
        ArgumentCaptor<NovelChapterDO> chapterCaptor = ArgumentCaptor.forClass(NovelChapterDO.class);
        verify(chapterMapper, times(2)).updateById(chapterCaptor.capture());
        NovelChapterDO finalUpdate = chapterCaptor.getAllValues().get(1);
        assertThat(finalUpdate.getContent()).startsWith(priorContent);
    }

    @Test
    @DisplayName("material resume：复用已有行（不再 insert）")
    void materialResumeReusesExisting() {
        NovelMaterialDO existing = new NovelMaterialDO();
        existing.setId(888L);
        existing.setStatus((short) 5);
        existing.setType("setting");
        when(materialMapper.selectById(888L)).thenReturn(existing);

        String priorContent = "已有素材内容：青石板巷...";
        GenerationStreamReq req = GenerationStreamReq.builder()
                .kind("material").targetId(888L).skillCode("novel.material")
                .userInput("继续写素材")
                .accumulated(priorContent)
                .resumeToken("rt")
                .build();

        service.generate(req);

        // 关键：resume 模式不 insert 全新行
        verify(materialMapper, times(0)).insert(any(NovelMaterialDO.class));
        // 但应 update（status 1 → 2）
        verify(materialMapper, times(2)).updateById(any(NovelMaterialDO.class));
        ArgumentCaptor<NovelMaterialDO> captor = ArgumentCaptor.forClass(NovelMaterialDO.class);
        verify(materialMapper, times(2)).updateById(captor.capture());
        NovelMaterialDO finalUpdate = captor.getAllValues().get(1);
        assertThat(finalUpdate.getStatus()).isEqualTo((short) 2);
        assertThat(finalUpdate.getContent()).startsWith(priorContent);
    }

    // ─────────────────────────────────────────────────────────────
    // resume token 校验
    // ─────────────────────────────────────────────────────────────

    @Test
    @DisplayName("verifyResumeToken：同 targetId+skillCode+length 同样 token")
    void verifyResumeTokenStableForSameInput() {
        GenerationStreamReq req = GenerationStreamReq.builder()
                .kind("chapter").targetId(1L).skillCode("s")
                .accumulated("12345")  // length=5
                .resumeToken(computeTokenForTest(1L, "s", 5))
                .build();
        assertThat(service.verifyResumeToken(req)).isTrue();
    }

    @Test
    @DisplayName("verifyResumeToken：不同 targetId → 拒绝")
    void verifyResumeTokenDifferentTargetId() {
        GenerationStreamReq req = GenerationStreamReq.builder()
                .kind("chapter").targetId(2L).skillCode("s")
                .accumulated("12345")
                .resumeToken(computeTokenForTest(1L, "s", 5))  // token 是 targetId=1 的
                .build();
        assertThat(service.verifyResumeToken(req)).isFalse();
    }

    @Test
    @DisplayName("verifyResumeToken：不同 accumulated.length → 拒绝")
    void verifyResumeTokenDifferentLength() {
        GenerationStreamReq req = GenerationStreamReq.builder()
                .kind("chapter").targetId(1L).skillCode("s")
                .accumulated("12345")
                .resumeToken(computeTokenForTest(1L, "s", 6))  // length 不匹配
                .build();
        assertThat(service.verifyResumeToken(req)).isFalse();
    }

    @Test
    @DisplayName("verifyResumeToken：空 resumeToken → 拒绝")
    void verifyResumeTokenEmpty() {
        GenerationStreamReq req = GenerationStreamReq.builder()
                .kind("chapter").targetId(1L).skillCode("s")
                .accumulated("x")
                .resumeToken("")
                .build();
        assertThat(service.verifyResumeToken(req)).isFalse();
    }

    @Test
    @DisplayName("verifyResumeToken：空 accumulated → 拒绝（不能 resume 没生成的内容）")
    void verifyResumeTokenEmptyAccumulated() {
        GenerationStreamReq req = GenerationStreamReq.builder()
                .kind("chapter").targetId(1L).skillCode("s")
                .accumulated(null)
                .resumeToken(computeTokenForTest(1L, "s", 0))
                .build();
        assertThat(service.verifyResumeToken(req)).isFalse();
    }

    /** 与 service.computeResumeToken 规则一致：SHA-256(targetId:skillCode:length). */
    private static String computeTokenForTest(long targetId, String skillCode, int len) {
        try {
            java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
            String raw = targetId + ":" + skillCode + ":" + len;
            byte[] hash = md.digest(raw.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : hash) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 算法不可用", e);
        }
    }
}