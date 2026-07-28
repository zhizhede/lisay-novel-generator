package com.zzdzz.ai.api.form;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.io.Serializable;

/**
 * 新增 ChatMessage 入参（直接 append message，不调 LLM）。
 */
@Data
public class ChatMessageCreateFormReq implements Serializable {

    @NotNull(message = "sessionId 不能为空")
    Long sessionId;

    @NotBlank(message = "role 不能为空")
    @Size(max = 16)
    String role;  // user / assistant / tool / system

    @NotBlank(message = "content 不能为空")
    String content;

    @Size(max = 64)
    String toolName;

    String toolCallId;

    String toolCalls;
}