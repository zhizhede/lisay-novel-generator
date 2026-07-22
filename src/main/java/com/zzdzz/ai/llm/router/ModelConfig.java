package com.zzdzz.ai.llm.router;

import lombok.Data;

import java.util.HashMap;
import java.util.Map;

/**
 * 单个模型的配置（绑定 application.yml 的 ai.models.list[].xxx）。
 *
 * <pre>
 * models:
 *   list:
 *     - code: "gpt-4o-mini"
 *       provider: "openai"
 *       type: CHAT
 *       enabled: true
 *       priority: 10
 *       max-tokens: 4096
 * </pre>
 */
@Data
public class ModelConfig {

    /** 模型唯一编码 */
    private String code;

    /** 所属 Provider 编码（对应 providers 段） */
    private String provider;

    /** 模型类型 */
    private ModelType type = ModelType.CHAT;

    /** 是否启用 */
    private boolean enabled = true;

    /** 路由优先级（数字越小越优先） */
    private int priority = 100;

    /** 模型本身支持的最大 token 数 */
    private int maxTokens = 4096;

    /** 透传额外参数（temperature / top_p 等），供 ContextBuilder 使用 */
    private Map<String, Object> params = new HashMap<>();
}
