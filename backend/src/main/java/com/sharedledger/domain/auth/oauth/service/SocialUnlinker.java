package com.sharedledger.domain.auth.oauth.service;

import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import com.sharedledger.domain.auth.oauth.client.OAuthClientRegistry;
import com.sharedledger.domain.auth.oauth.entity.OAuthProvider;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 연결 해제·탈퇴가 커밋된 뒤 제공자 쪽 앱 연결도 끊는다 (요청 스레드 밖에서 — 제공자가 느려도 응답은 바로).
 * 실패해도 우리 쪽 연결은 이미 지워졌으므로 기록만 남긴다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SocialUnlinker {

    public record SocialUnlinkRequested(OAuthProvider provider, String providerUserId) {
    }

    private final OAuthClientRegistry registry;

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void unlink(SocialUnlinkRequested event) {
        registry.find(event.provider()).ifPresent(client -> {
            try {
                client.unlink(event.providerUserId());
            } catch (RuntimeException e) {
                log.warn("제공자 연결 끊기 실패: provider={}, reason={}", event.provider(), e.getMessage());
            }
        });
    }
}
