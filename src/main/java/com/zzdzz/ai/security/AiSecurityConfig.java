package com.zzdzz.ai.security;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * AI 安全配置（预留）
 *
 * <p>P1：空壳，仅做占位与启动期日志哨兵
 * <p>P2：加入 AC 自动机（敏感词）+ Bucket4j（速率限制）+ 注入检测
 *
 * @author lisay-govel-generator
 * @since P1
 */
@Slf4j
@Component
public class AiSecurityConfig {

    public AiSecurityConfig() {
        log.info("[AiSecurityConfig] P1 空壳就绪，P2 将引入敏感词 / 限流 / 注入检测");
    }
}
