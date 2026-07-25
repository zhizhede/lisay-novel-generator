package com.zzdzz.ai.common;

/**
 * AI 模块元信息（仅用于日志 / 监控打点）
 *
 * <p>DEEP：为什么不放 {@code application-info.properties}？
 * 答：本模块与 Spring Boot Actuator 解耦，避免引入额外依赖。
 */
public final class AiModuleInfo {

    private AiModuleInfo() {}

    public static final String MODULE_NAME = "lisay-govel-generator-ai";
    public static final String MODULE_VERSION = "P1.0.0";
    public static final String MODULE_PHASE = "P1-SkillEngine";
}
