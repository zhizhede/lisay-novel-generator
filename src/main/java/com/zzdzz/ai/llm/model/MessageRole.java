package com.zzdzz.ai.llm.model;

import lombok.Getter;

import java.util.Arrays;

/**
 * 消息角色枚举（OpenAI 协议）。
 */
@Getter
public enum MessageRole {
    SYSTEM("system"),
    USER("user"),
    ASSISTANT("assistant"),
    TOOL("tool");

    private final String wireValue;

    MessageRole(String wireValue) {
        this.wireValue = wireValue;
    }

    /** 从线协议字符串反向解析（不区分大小写）。 */
    public static MessageRole fromWire(String wire) {
        if (wire == null) {
            return USER;
        }
        return Arrays.stream(values())
                .filter(r -> r.wireValue.equalsIgnoreCase(wire))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("未知 role: " + wire));
    }
}
