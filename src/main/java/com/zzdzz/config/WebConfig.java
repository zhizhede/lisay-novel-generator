package com.zzdzz.config;

import com.zzdzz.auth.interceptor.AuthInterceptor;
import com.zzdzz.common.web.filter.TraceFilter;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Web 配置：注册拦截器 + 跨域 + TraceFilter
 */
@Configuration
@RequiredArgsConstructor
public class WebConfig implements WebMvcConfigurer {

    private final AuthInterceptor authInterceptor;
    private final TraceFilter traceFilter;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(authInterceptor)
                .addPathPatterns("/api/**");
    }

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        // 同时支持：
        //   1) http://localhost:*  （前后端 dev server，常见 5173 / 8080）
        //   2) "null"             （file:// 协议打开的本地测试 HTML —— 浏览器 Origin header 是 "null"）
        //   3) http://127.0.0.1:* （兼容 IP 直连）
        registry.addMapping("/api/**")
                .allowedOriginPatterns("http://localhost:*", "http://127.0.0.1:*", "null")
                .allowedMethods("GET", "POST", "PUT", "DELETE", "OPTIONS")
                .allowedHeaders("*")
                .exposedHeaders("Authorization")
                .allowCredentials(true)
                .maxAge(3600);
    }

    /**
     * 注册 TraceFilter 到 Filter 链（@Order(HIGHEST_PRECEDENCE) 已在 TraceFilter 类上声明，
     * 但 FilterRegistrationBean 也需要显式设 order 才能稳定生效）。
     *
     * <p>URL 模式：拦截 /api/** 全部业务端点（含多段路径）；非 /api 路径（actuator / 静态资源）跳过。
     */
    @Bean
    public FilterRegistrationBean<TraceFilter> traceFilterRegistration() {
        FilterRegistrationBean<TraceFilter> registration = new FilterRegistrationBean<>(traceFilter);
        registration.addUrlPatterns("/api/*", "/api/**");
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE);
        registration.setName("traceFilter");
        return registration;
    }
}
