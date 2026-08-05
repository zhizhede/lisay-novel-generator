package com.zzdzz.business.novel.common;

import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SchemaValidatorsConfig;
import com.networknt.schema.SpecVersion;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * SchemaValidator 配置类（P4 D-9）。
 *
 * <p>提供 {@link JsonSchemaFactory} Bean（spec 2020-12）。
 *
 * @author P4-novel-team
 */
@Configuration
public class SchemaValidatorConfig {

    /**
     * 配置 JSON Schema 工厂：使用 2020-12 规范版本，宽松模式关闭（默认严格）。
     */
    @Bean
    public JsonSchemaFactory jsonSchemaFactory() {
        SchemaValidatorsConfig config = new SchemaValidatorsConfig();
        config.setFailFast(false);
        return JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012);
    }
}