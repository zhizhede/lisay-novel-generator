package com.zzdzz.common.jwt;

import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Optional;

/**
 * 从 HTTP 请求头中提取 JWT token 的小工具。
 *
 * <p>目的：让 AuthInterceptor 和 logout 控制器共用同一套 header / prefix 配置，
 * 避免 headerName 或 prefix 改动后漏改一处导致登录态丢失。
 */
@Component
public class JwtHeaderExtractor {

    @Value("${jwt.header}")
    private String headerName;

    @Value("${jwt.prefix}")
    private String prefix;

    public String getHeaderName() {
        return headerName;
    }

    public String getPrefix() {
        return prefix;
    }

    /**
     * 从 Request Header 中提取 token（不含 prefix）。
     *
     * @return token 字符串；如果 header 不存在或前缀不匹配，返回 empty
     */
    public Optional<String> extract(HttpServletRequest request) {
        if (request == null) {
            return Optional.empty();
        }
        String header = request.getHeader(headerName);
        if (header == null || !header.startsWith(prefix)) {
            return Optional.empty();
        }
        String token = header.substring(prefix.length()).trim();
        return token.isEmpty() ? Optional.empty() : Optional.of(token);
    }
}