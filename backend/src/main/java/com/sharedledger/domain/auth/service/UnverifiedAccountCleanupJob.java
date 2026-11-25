package com.sharedledger.domain.auth.service;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

import lombok.RequiredArgsConstructor;

/**
 * 미인증 계정 정리를 1시간마다 실행 (D-53). 서버 한 대 기준 — 여러 대로 늘리면 한 대에서만 돌게 바꾼다.
 * 테스트에서는 app.email-verification.cleanup-enabled=false 로 끄고 서비스를 직접 부른다.
 */
@Configuration
@EnableScheduling
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "app.email-verification", name = "cleanup-enabled", havingValue = "true", matchIfMissing = true)
public class UnverifiedAccountCleanupJob {

    private final UnverifiedAccountCleanupService cleanupService;

    @Scheduled(initialDelayString = "PT5M", fixedDelayString = "PT1H")
    public void run() {
        cleanupService.runOnce();
    }
}
