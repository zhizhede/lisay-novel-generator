package com.zzdzz.business.novel.common;

import com.zzdzz.common.exception.BizException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("P4 D-9: ajv JSON Schema 校验测试")
class SchemaValidatorTest {

    private SchemaValidator validator;

    @BeforeEach
    void setUp() {
        com.fasterxml.jackson.databind.ObjectMapper om = new com.fasterxml.jackson.databind.ObjectMapper();
        com.networknt.schema.JsonSchemaFactory factory =
                com.networknt.schema.JsonSchemaFactory.getInstance(
                        com.networknt.schema.SpecVersion.VersionFlag.V202012);
        validator = new SchemaValidator(om, factory);
        validator.warmup();
    }

    @Test
    @DisplayName("FULL happy path")
    void fullHappyPath() {
        String json = "{\"metadata\":{\"name\":\"天满光\",\"blank_permission\":\"CORE_LOCKED_SURFACE_LIMITED\",\"core_type\":\"STATIC\",\"level\":\"L1\"}," +
                "\"external_impression\":{\"general\":\"元气活泼的阳光角色\",\"multi_view\":[\"温暖活力\",\"偶尔冒失\"],\"limit\":\"不允许突然深沉算计\"}," +
                "\"inner_core\":{\"fear\":\"被同伴抛弃\",\"desire\":\"维系稳定羁绊\",\"self_logic\":\"通过持续活力证明位置\",\"limit\":\"内核锁定\"}," +
                "\"behavior_rules\":{\"normal\":\"主动活跃气氛\",\"trigger_condition\":\"感受到被抛弃信号\",\"trigger_performance\":\"沉默卡顿\",\"reset_condition\":\"同伴明确肯定\"}," +
                "\"detail_pool\":{\"must_have\":[\"面包狂热\",\"的说口癖\"],\"casual\":[\"喜欢跑步\"],\"limit\":\"不杜撰极端私密\"}," +
                "\"writing_prohibitions\":[\"禁止突然深沉算计\",\"禁止彻底黑化\",\"禁止脸谱化\",\"禁止过度揭示\",\"禁止一次彻底放下\"]}";
        assertDoesNotThrow(() -> validator.validate("FULL", json));
    }

    @Test
    @DisplayName("FULL sad path: missing prohibitions")
    void fullMissingProhibitions() {
        String json = "{\"metadata\":{\"name\":\"天满光\",\"blank_permission\":\"CORE_LOCKED_SURFACE_LIMITED\",\"core_type\":\"STATIC\",\"level\":\"L1\"}," +
                "\"external_impression\":{\"general\":\"元气活泼的阳光角色\",\"multi_view\":[\"温暖活力\"],\"limit\":\"不允许突然深沉算计\"}," +
                "\"inner_core\":{\"fear\":\"被同伴抛弃\",\"desire\":\"维系稳定羁绊\",\"self_logic\":\"通过持续活力证明位置\",\"limit\":\"内核锁定\"}," +
                "\"behavior_rules\":{\"normal\":\"主动活跃气氛\",\"trigger_condition\":\"感受到被抛弃信号\",\"trigger_performance\":\"沉默卡顿\",\"reset_condition\":\"同伴明确肯定\"}," +
                "\"detail_pool\":{\"must_have\":[\"面包狂热\"],\"casual\":[\"喜欢跑步\"],\"limit\":\"不杜撰极端私密\"}}";
        List<String> violations = validator.collectViolations("FULL", json);
        assertFalse(violations.isEmpty(), "应检测到 writing_prohibitions 缺失");
    }

    @Test
    @DisplayName("FULL sad path: invalid blank_permission enum")
    void fullInvalidEnum() {
        String json = "{\"metadata\":{\"name\":\"天满光\",\"blank_permission\":\"INVALID_VALUE\",\"core_type\":\"STATIC\",\"level\":\"L1\"}," +
                "\"external_impression\":{\"general\":\"元气活泼的阳光角色\",\"multi_view\":[\"温暖活力\"],\"limit\":\"不允许突然深沉算计\"}," +
                "\"inner_core\":{\"fear\":\"被同伴抛弃\",\"desire\":\"维系稳定羁绊\",\"self_logic\":\"通过持续活力证明位置\",\"limit\":\"内核锁定\"}," +
                "\"behavior_rules\":{\"normal\":\"主动活跃气氛\",\"trigger_condition\":\"感受到被抛弃信号\",\"trigger_performance\":\"沉默卡顿\",\"reset_condition\":\"同伴明确肯定\"}," +
                "\"detail_pool\":{\"must_have\":[\"面包狂热\"],\"casual\":[\"喜欢跑步\"],\"limit\":\"不杜撰极端私密\"}," +
                "\"writing_prohibitions\":[\"禁止突然深沉算计\",\"禁止彻底黑化\",\"禁止脸谱化\",\"禁止过度揭示\",\"禁止一次彻底放下\"]}";
        List<String> violations = validator.collectViolations("FULL", json);
        assertFalse(violations.isEmpty());
    }

    @Test
    @DisplayName("FULL sad path: 7 prohibitions exceed max=6")
    void fullTooManyProhibitions() {
        String json = "{\"metadata\":{\"name\":\"天满光\",\"blank_permission\":\"CORE_LOCKED_SURFACE_LIMITED\",\"core_type\":\"STATIC\",\"level\":\"L1\"}," +
                "\"external_impression\":{\"general\":\"元气活泼的阳光角色\",\"multi_view\":[\"温暖活力\"],\"limit\":\"不允许突然深沉算计\"}," +
                "\"inner_core\":{\"fear\":\"被同伴抛弃\",\"desire\":\"维系稳定羁绊\",\"self_logic\":\"通过持续活力证明位置\",\"limit\":\"内核锁定\"}," +
                "\"behavior_rules\":{\"normal\":\"主动活跃气氛\",\"trigger_condition\":\"感受到被抛弃信号\",\"trigger_performance\":\"沉默卡顿\",\"reset_condition\":\"同伴明确肯定\"}," +
                "\"detail_pool\":{\"must_have\":[\"面包狂热\"],\"casual\":[\"喜欢跑步\"],\"limit\":\"不杜撰极端私密\"}," +
                "\"writing_prohibitions\":[\"a\",\"b\",\"c\",\"d\",\"e\",\"f\",\"g\"]}";
        List<String> violations = validator.collectViolations("FULL", json);
        assertFalse(violations.isEmpty());
    }

    @Test
    @DisplayName("SIMPLE happy path")
    void simpleHappyPath() {
        String json = "{\"metadata\":{\"name\":\"梦之咲普通学生\",\"blank_permission\":\"CORE_LOCKED_SURFACE_LIMITED\",\"core_type\":\"STATIC\",\"level\":\"L3\"}," +
                "\"external_impression\":{\"general\":\"围观欢呼群体反应\",\"multi_view\":[\"群体\"]}," +
                "\"inner_core\":{\"fear\":\"群体无个体恐惧\",\"desire\":\"群体无个体渴望\"}," +
                "\"behavior_rules\":{\"normal\":\"群体反应模板\",\"trigger_condition\":\"偶像出现\",\"trigger_performance\":\"欢呼\"}," +
                "\"writing_prohibitions\":[\"禁止个体化\",\"禁止赋予内核\",\"禁止添加背景\"]}";
        assertDoesNotThrow(() -> validator.validate("SIMPLE", json));
    }

    @Test
    @DisplayName("LITE happy path")
    void liteHappyPath() {
        String json = "{\"metadata\":{\"name\":\"路人A\",\"level\":\"L4\"}," +
                "\"function_tags\":[\"围观\",\"欢呼\"]," +
                "\"must_have_reactions\":[{\"trigger\":\"偶像出现\",\"response\":\"哇——\"}]}";
        assertDoesNotThrow(() -> validator.validate("LITE", json));
    }

    @Test
    @DisplayName("LITE sad path: missing reactions")
    void liteMissingReactions() {
        String json = "{\"metadata\":{\"name\":\"路人A\",\"level\":\"L4\"},\"function_tags\":[\"围观\"]}";
        List<String> violations = validator.collectViolations("LITE", json);
        assertFalse(violations.isEmpty());
    }

    @ParameterizedTest
    @ValueSource(strings = {"FULL", "SIMPLE", "LITE"})
    void unknownTemplateLevel(String level) {
        assertThrows(BizException.class, () -> validator.validate("UNKNOWN_" + level, "{}"));
    }

    @Test
    void invalidJson() {
        List<String> violations = validator.collectViolations("FULL", "{invalid json");
        assertFalse(violations.isEmpty());
    }
}