package com.sharedledger.global.config;

import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 허용할 프론트엔드 Origin 목록. 환경변수 {@code CORS_ALLOWED_ORIGINS} (쉼표 구분)로 설정한다.
 */
@ConfigurationProperties(prefix = "app.cors")
public record CorsProperties(List<String> allowedOrigins) {

    public CorsProperties {
        allowedOrigins = allowedOrigins == null ? List.of() : List.copyOf(allowedOrigins);
    }
}
