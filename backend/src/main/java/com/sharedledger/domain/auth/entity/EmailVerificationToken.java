package com.sharedledger.domain.auth.entity;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 가입 이메일 인증 토큰 (D-50). 원문은 메일 링크에만 있고 DB 에는 SHA-256 해시만 저장한다.
 * 24시간 유효, 1회용.
 */
@Getter
@Entity
@Table(name = "email_verification_tokens")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class EmailVerificationToken {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "token_hash", nullable = false, length = 64)
    private String tokenHash;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "used_at")
    private Instant usedAt;

    @Column(name = "requested_ip", length = 45)
    private String requestedIp;

    /** 주입된 Clock 기준 (발송 간격·시간당 한도 계산이 같은 시계를 쓰도록) */
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    private EmailVerificationToken(Long userId, String tokenHash, Instant createdAt, Instant expiresAt, String requestedIp) {
        this.userId = userId;
        this.tokenHash = tokenHash;
        this.createdAt = createdAt;
        this.expiresAt = expiresAt;
        this.requestedIp = requestedIp;
    }

    public static EmailVerificationToken issue(Long userId, String tokenHash, Instant now, Instant expiresAt, String requestedIp) {
        return new EmailVerificationToken(userId, tokenHash, now, expiresAt, requestedIp);
    }

    /** 아직 쓰지 않았고 만료 전이면 사용할 수 있다 */
    public boolean isUsable(Instant now) {
        return usedAt == null && now.isBefore(expiresAt);
    }

    public void markUsed(Instant now) {
        this.usedAt = now;
    }
}
