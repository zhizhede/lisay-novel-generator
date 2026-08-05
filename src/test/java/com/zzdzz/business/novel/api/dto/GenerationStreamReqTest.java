package com.zzdzz.business.novel.api.dto;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * GenerationStreamReq DTO + ResumeToken 计算 测试。
 *
 * <h3>覆盖目标</h3>
 * <ul>
 *   <li>builder 链式生成</li>
 *   <li>Jackson 序列化 / 反序列化（含 kind / targetId / skillCode / userInput / skeletonCode / extra / accumulated / resumeToken）</li>
 *   <li>不可变性：@Value 字段全部 final</li>
 *   <li>resume 字段与普通字段共存</li>
 * </ul>
 *
 * @author novel-generator
 * @since P4 D-16
 */
@DisplayName("GenerationStreamReq DTO + JSON 序列化")
class GenerationStreamReqTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    @DisplayName("builder 链式：所有字段正确")
    void builderWorks() {
        GenerationStreamReq req = GenerationStreamReq.builder()
                .kind("chapter")
                .targetId(42L)
                .skillCode("novel.chapter-gen")
                .userInput("续写：第 3 章")
                .skeletonCode("v1-full")
                .extra(Map.of("temperature", 0.7))
                .accumulated("前文：")
                .resumeToken("abc123")
                .build();

        assertThat(req.getKind()).isEqualTo("chapter");
        assertThat(req.getTargetId()).isEqualTo(42L);
        assertThat(req.getSkillCode()).isEqualTo("novel.chapter-gen");
        assertThat(req.getUserInput()).isEqualTo("续写：第 3 章");
        assertThat(req.getSkeletonCode()).isEqualTo("v1-full");
        assertThat(req.getExtra()).containsEntry("temperature", 0.7);
        assertThat(req.getAccumulated()).isEqualTo("前文：");
        assertThat(req.getResumeToken()).isEqualTo("abc123");
    }

    @Test
    @DisplayName("toBuilder 在 resume 场景下重建（保持不可变）")
    void toBuilderRebuilds() {
        GenerationStreamReq original = GenerationStreamReq.builder()
                .kind("chapter").targetId(1L).skillCode("x").userInput("y")
                .build();
        GenerationStreamReq withResume = original.toBuilder()
                .accumulated("前文")
                .resumeToken("token-xxx")
                .build();

        assertThat(original.getAccumulated()).as("原对象不可变").isNull();
        assertThat(withResume.getAccumulated()).isEqualTo("前文");
        assertThat(withResume.getResumeToken()).isEqualTo("token-xxx");
        // 其他字段保留
        assertThat(withResume.getKind()).isEqualTo("chapter");
    }

    @Test
    @DisplayName("Jackson 序列化：8 个字段都正确写出")
    void jacksonSerialize() throws Exception {
        GenerationStreamReq req = GenerationStreamReq.builder()
                .kind("outline")
                .targetId(99L)
                .skillCode("novel.outline-gen")
                .userInput("主题：校园奇幻")
                .skeletonCode("v1-simple")
                .extra(Map.of("maxTokens", 4096))
                .accumulated("已生成：")
                .resumeToken("xyz789")
                .build();

        String json = mapper.writeValueAsString(req);

        // 所有字段在 JSON 中可见
        assertThat(json).contains("\"kind\":\"outline\"");
        assertThat(json).contains("\"targetId\":99");
        assertThat(json).contains("\"skillCode\":\"novel.outline-gen\"");
        assertThat(json).contains("\"userInput\":\"主题：校园奇幻\"");
        assertThat(json).contains("\"skeletonCode\":\"v1-simple\"");
        assertThat(json).contains("\"accumulated\":\"已生成：\"");
        assertThat(json).contains("\"resumeToken\":\"xyz789\"");
        assertThat(json).contains("\"maxTokens\":4096");
    }

    @Test
    @DisplayName("Jackson 反序列化：8 个字段都能读回")
    void jacksonDeserialize() throws Exception {
        String json = "{\"kind\":\"chapter-outline\",\"targetId\":7,"
                + "\"skillCode\":\"novel.co\",\"userInput\":\"hello\","
                + "\"skeletonCode\":\"v1-lite\",\"extra\":{\"k\":\"v\"},"
                + "\"accumulated\":\"前文\",\"resumeToken\":\"rt-001\"}";

        GenerationStreamReq req = mapper.readValue(json, GenerationStreamReq.class);

        assertThat(req.getKind()).isEqualTo("chapter-outline");
        assertThat(req.getTargetId()).isEqualTo(7L);
        assertThat(req.getSkillCode()).isEqualTo("novel.co");
        assertThat(req.getUserInput()).isEqualTo("hello");
        assertThat(req.getSkeletonCode()).isEqualTo("v1-lite");
        assertThat(req.getExtra()).containsEntry("k", "v");
        assertThat(req.getAccumulated()).isEqualTo("前文");
        assertThat(req.getResumeToken()).isEqualTo("rt-001");
    }

    @Test
    @DisplayName("省略字段也能反序列化（accumulated / resumeToken 可空）")
    void jacksonDeserializeWithMissingFields() throws Exception {
        String json = "{\"kind\":\"chapter\",\"targetId\":1,"
                + "\"skillCode\":\"s\",\"userInput\":\"u\"}";

        GenerationStreamReq req = mapper.readValue(json, GenerationStreamReq.class);

        assertThat(req.getKind()).isEqualTo("chapter");
        assertThat(req.getTargetId()).isEqualTo(1L);
        assertThat(req.getAccumulated()).isNull();
        assertThat(req.getResumeToken()).isNull();
        assertThat(req.getExtra()).isNull();
    }

    @Test
    @DisplayName("含中文 userInput 序列化保留中文（不乱码）")
    void chineseUserInput() throws Exception {
        GenerationStreamReq req = GenerationStreamReq.builder()
                .kind("chapter")
                .targetId(1L)
                .skillCode("s")
                .userInput("我是猫。还没名没姓。")
                .build();

        String json = mapper.writeValueAsString(req);
        // JSON 含 UTF-8 中文（不转义为 backslash-u）
        assertThat(json).contains("我是猫");
        // 反序列化回来仍然正确
        GenerationStreamReq back = mapper.readValue(json, GenerationStreamReq.class);
        assertThat(back.getUserInput()).isEqualTo("我是猫。还没名没姓。");
    }
}