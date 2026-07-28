package com.zzdzz.ai.api.form;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.io.Serializable;

/**
 * Client 端 - AI 对话测试入参（仿照豆包对话框测试用，P3-now 2026-07-29）。
 *
 * <p>路径：{@code POST /api/client/ai/chat/invoke}。
 *
 * <h3>设计要点</h3>
 * <ul>
 *   <li><b>modelId 强类型</b>：用 {@link Long} 而非 modelCode 字符串，避免前端拼错</li>
 *   <li><b>modelId 可空</b>：null → 后端用默认 CHAT Model（{@code is_default=1}）</li>
 *   <li><b>userInput 必填 + 长度限制</b>：复用 {@code AI_INPUT_TOO_LONG} 校验</li>
 *   <li><b>可选 systemPrompt</b>：前端可自定义系统提示（仿照豆包的"角色设定"）</li>
 * </ul>
 */
@Data
public class ChatInvokeFormReq implements Serializable {

    /** 目标 Model 主键（null → 用默认 Model）。 */
    @Positive(message = "modelId 必须为正数")
    Long modelId;

    /** 系统提示词（可空；为空则不传 system 消息）。 */
    @Size(max = 4000, message = "systemPrompt 不能超过 4000 字符")
    String systemPrompt;

    /** 用户输入（必填）。 */
    @NotBlank(message = "userInput 不能为空")
    @Size(max = 8000, message = "userInput 不能超过 8000 字符")
    String userInput;

    /** 温度（0~2）；null → 用 Model 默认。 */
    Double temperature;

    /** 最大生成 token 数；null → 用 Model 默认。 */
    Integer maxTokens;

    /** 关联的 ChatSession ID（null → 不持久化，只做单次调用）。 */
    @Positive(message = "sessionId 必须为正数")
    Long sessionId;
}