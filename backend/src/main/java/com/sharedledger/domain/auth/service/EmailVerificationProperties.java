package com.sharedledger.domain.auth.service;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/**
 * 가입 이메일 인증 (D-50).
 *
 * @param ttl         링크 유효 시간
 * @param resendAfter 같은 계정으로 다시 보내기까지 기다리는 시간 (메일 폭탄 방지)
 * @param maxPerHour  같은 계정으로 한 시간에 보내는 최대 횟수
 */
@Validated
@ConfigurationProperties(prefix = "app.email-verification")
public record EmailVerificationProperties(@NotNull Duration ttl, @NotNull Duration resendAfter, @Min(1) int maxPerHour) {
}
