package com.zzdzz.ai.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zzdzz.ai.security.InputLengthGuard;
import com.zzdzz.ai.skill.engine.SkillEngine;
import com.zzdzz.ai.skill.model.SkillResponse;
import com.zzdzz.common.exception.BizException;
import com.zzdzz.common.exception.GlobalExceptionAdvice;
import com.zzdzz.common.result.ResultCode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;

import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * SkillInvokeController HTTP 层契约测试（MockMvc 独立模式）。
 *
 * <p>采用 {@code MockMvcBuilders.standaloneSetup} 而非 {@code @WebMvcTest}：
 * <ul>
 *   <li>避免 {@code @MapperScan} 触发 MyBatis-Plus 装配（@WebMvcTest 不加载持久层）</li>
 *   <li>避免全局拦截器/拦截器依赖问题（JwtUtil 等）</li>
 *   <li>毫秒级启动，仅测试 Controller 本体</li>
 * </ul>
 *
 * <p>覆盖：
 * <ul>
 *   <li>合法请求 → 200 + code=0 + content 透传</li>
 *   <li>Bean Validation 失败（缺字段 / 超长）</li>
 *   <li>InputLengthGuard 拦截 → 业务码透传</li>
 *   <li>Engine 抛 BizException → 通过 GlobalExceptionHandler 翻译</li>
 * </ul>
 *
 * @author zzdzz
 */
@DisplayName("SkillInvokeController HTTP 契约")
class SkillInvokeControllerTest {

    private MockMvc mvc;
    private SkillEngine engine;
    private InputLengthGuard guard;
    private final ObjectMapper mapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        engine = mock(SkillEngine.class);
        guard = mock(InputLengthGuard.class);

        SkillInvokeController controller = new SkillInvokeController(engine, guard);

        // 必须显式配置 Validator，否则 @Valid 不生效
        LocalValidatorFactoryBean validator = new LocalValidatorFactoryBean();
        validator.afterPropertiesSet();

        mvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionAdvice(null))
                .setValidator(validator)
                .build();
    }

    @Test
    @DisplayName("合法请求 → 200 + code=0 + content 透传")
    void shouldReturnSuccessOnValidRequest() throws Exception {
        when(engine.invoke(any())).thenReturn(
                SkillResponse.builder()
                        .success(true)
                        .content("玄幻大纲内容")
                        .usedModel("gpt-4o-mini")
                        .skillCode("novel.outline")
                        .latencyMillis(123L)
                        .invokedAt(OffsetDateTime.now())
                        .build());

        Map<String, Object> body = new HashMap<>();
        body.put("skillCode", "novel.outline");
        body.put("userInput", "写玄幻大纲");
        body.put("vars", Map.of("genre", "玄幻"));

        mvc.perform(post("/api/client/ai/skill/invoke")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(body)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.success").value(true))
                .andExpect(jsonPath("$.data.content").value("玄幻大纲内容"))
                .andExpect(jsonPath("$.data.usedModel").value("gpt-4o-mini"));

        verify(guard).check(any());
        verify(engine).invoke(any());
    }

    @Test
    @DisplayName("skillCode 缺失 → Bean Validation 返回 2000 (BAD_REQUEST)")
    void shouldRejectWhenSkillCodeMissing() throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("userInput", "hi");
        // skillCode 缺失，触发 @NotBlank 验证失败

        mvc.perform(post("/api/client/ai/skill/invoke")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(body)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(ResultCode.BAD_REQUEST.getCode()));
    }

    @Test
    @DisplayName("userInput 缺失 → Bean Validation 返回 2000")
    void shouldRejectWhenUserInputMissing() throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("skillCode", "novel.outline");
        // userInput 缺失

        mvc.perform(post("/api/client/ai/skill/invoke")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(body)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(ResultCode.BAD_REQUEST.getCode()));
    }

    @Test
    @DisplayName("userInput 超 4000 → Bean Validation 返回 2000")
    void shouldRejectWhenUserInputTooLong() throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("skillCode", "x");
        body.put("userInput", "a".repeat(4001));

        mvc.perform(post("/api/client/ai/skill/invoke")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(body)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(ResultCode.BAD_REQUEST.getCode()));
    }

    @Test
    @DisplayName("InputLengthGuard 拦截 → code=4331 (AI_INPUT_INVALID_CHARSET)")
    void shouldPropagateInputGuardError() throws Exception {
        org.mockito.Mockito.doThrow(new BizException(ResultCode.AI_INPUT_INVALID_CHARSET, "skillCode 字符集非法"))
                .when(guard).check(any());

        Map<String, Object> body = new HashMap<>();
        body.put("skillCode", "BAD/CODE");
        body.put("userInput", "hi");

        mvc.perform(post("/api/client/ai/skill/invoke")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(body)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(ResultCode.AI_INPUT_INVALID_CHARSET.getCode()));
    }

    @Test
    @DisplayName("Engine 抛 BizException → 通过 GlobalExceptionHandler 翻译")
    void shouldPropagateEngineBizException() throws Exception {
        when(engine.invoke(any())).thenThrow(
                new BizException(ResultCode.AI_CONFIG_SKILL_NOT_FOUND, "Skill 不存在"));

        Map<String, Object> body = new HashMap<>();
        body.put("skillCode", "ghost");
        body.put("userInput", "hi");

        mvc.perform(post("/api/client/ai/skill/invoke")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(body)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(ResultCode.AI_CONFIG_SKILL_NOT_FOUND.getCode()));
    }
}