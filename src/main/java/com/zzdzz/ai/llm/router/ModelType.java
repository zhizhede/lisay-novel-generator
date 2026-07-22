package com.zzdzz.ai.llm.router;

import lombok.Getter;

/**
 * 模型类型枚举。
 */
@Getter
public enum ModelType {
    CHAT("chat"),
    EMBED("embed"),
    RERANK("rerank");

    private final String wireValue;

    ModelType(String wireValue) {
        this.wireValue = wireValue;
    }
}
