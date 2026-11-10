package com.sharedledger.global.security;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import jakarta.validation.constraints.NotBlank;

/** Refresh Token 쿠키 설정 (D-20: HttpOnly · Secure · SameSite · Path 제한). */
@Validated
@ConfigurationProperties(prefix = "app.auth.refresh-cookie")
public record RefreshCookieProperties(
        @NotBlank String name,
        @NotBlank String path,
        @NotBlank String sameSite,
        boolean secure
) {
}
