package com.sharedledger.global.security.ratelimit;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/**
 * 로그인 무차별 대입 방어 설정 (D-29).
 * <ul>
 *   <li>loginLock: 계정 잠금 — (계정, IP) 기준 연속 실패 + 계정 전체 기준 실패</li>
 *   <li>rateLimit: IP 별 인증 API 호출 횟수 제한</li>
 * </ul>
 */
@Validated
@ConfigurationProperties(prefix = "app.security")
public record AuthLimitProperties(@Valid @NotNull LoginLock loginLock, @Valid @NotNull RateLimit rateLimit) {

    /**
     * @param maxFailuresPerIp      같은 IP 에서 한 계정에 연속 실패 허용 횟수 (초과 시 잠금)
     * @param maxFailuresPerAccount 모든 IP 합산 실패 허용 횟수 (분산 공격 대비)
     * @param window                실패 횟수를 세는 기간
     * @param lockDuration          잠금 시간
     */
    public record LoginLock(@Min(1) int maxFailuresPerIp, @Min(1) int maxFailuresPerAccount,
                            @NotNull Duration window, @NotNull Duration lockDuration) {
    }

    /** IP 별 허용 횟수 (enabled=false 면 IP 제한을 끈다 — 로컬 부하 테스트 등) */
    public record RateLimit(boolean enabled, @Min(1) int loginPerMinute, @Min(1) int signupPerTenMinutes,
                            @Min(1) int emailCheckPerMinute, @Min(1) int refreshPerMinute,
                            @Min(1) int passwordResetPerTenMinutes, @Min(1) int oauthPerMinute) {
    }
}
