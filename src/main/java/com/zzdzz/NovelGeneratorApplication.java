package com.zzdzz;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/**
 * 小说生成器启动类
 */
@SpringBootApplication
@ConfigurationPropertiesScan("com.zzdzz.common.config")
@MapperScan("com.zzdzz.**.mapper")
public class NovelGeneratorApplication {

    public static void main(String[] args) {
        SpringApplication.run(NovelGeneratorApplication.class, args);
    }
}