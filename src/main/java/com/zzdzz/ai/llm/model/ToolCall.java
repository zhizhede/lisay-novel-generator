package com.zzdzz.ai.llm.model;

import lombok.Builder;
import lombok.NonNull;
import lombok.Value;

import java.util.Map;

/**
 * 工具调用（Function Calling 协议）。
 *
 * <p>P1 暂不实现 Tool 执行逻辑，仅作为值对象预留——P2 真正使用。
 */
@Value
@Builder(toBuilder = true)
public class ToolCall {

    /** 上游生成的工具调用 ID（用于回传 tool 角色消息） */
    @NonNull String id;

    /** 工具类型（当前恒为 "function"） */
    @NonNull String type;

    /** 工具函数名 */
    @NonNull String functionName;

    /** 函数参数（已 JSON 解析为 Map） */
    Map<String, Object> arguments;
}
