package com.zzdzz;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 小说生成器启动类。
 *
 * <p>Mapper 扫描路径（多 basePackages）：
 * <ul>
 *   <li>{@code com.zzdzz.**.mapper} — 旧业务模块 mapper（约定路径）</li>
 *   <li>{@code com.zzdzz.ai.persistence} — AI 框架 P1 mapper（不强制 .mapper 后缀）</li>
 * </ul>
 */
@SpringBootApplication
@ConfigurationPropertiesScan("com.zzdzz.common.config")
@MapperScan({
        "com.zzdzz.**.mapper",
        "com.zzdzz.ai.persistence"
})
@EnableScheduling
public class NovelGeneratorApplication {

    public static void main(String[] args) {
        SpringApplication.run(NovelGeneratorApplication.class, args);
    }
}