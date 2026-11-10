package com.sharedledger.domain.auth.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.sharedledger.domain.auth.entity.RefreshToken;
import com.sharedledger.domain.auth.entity.RevokeReason;
import com.sharedledger.domain.auth.repository.RefreshTokenRepository;
import com.sharedledger.global.error.BusinessException;
import com.sharedledger.global.error.ErrorCode;
import com.sharedledger.global.security.JwtProperties;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Refresh Token 발급·회전·폐기.
 * <ul>
 *   <li>원문은 256bit 난수(base64url)이며 DB 에는 SHA-256 해시만 저장한다.</li>
 *   <li>사용할 때마다 폐기하고 같은 family 로 새 토큰을 발급한다(회전).</li>
 *   <li>이미 폐기된 토큰이 다시 오면: 회전(ROTATED)으로 폐기된 지 grace 이내 → 여러 탭의 동시 요청으로 보고 거절만,
 *       grace 이후 → 탈취로 보고 family 전체를 폐기한다. 그 외 사유로 폐기된 토큰은 그냥 거절한다.</li>
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RefreshTokenService {

    private static final int TOKEN_BYTES = 32;

    private final RefreshTokenRepository refreshTokenRepository;
    private final JwtProperties jwtProperties;
    private final Clock clock;
    private final SecureRandom secureRandom = new SecureRandom();

    public record IssuedRefreshToken(String rawToken, Instant expiresAt) {
    }

    public record Rotation(Long userId, IssuedRefreshToken token) {
    }

    @Transactional
    public IssuedRefreshToken issueNewFamily(Long userId, ClientInfo client) {
        return issue(userId, UUID.randomUUID(), client);
    }

    /** 실패(BusinessException) 시에도 family 폐기는 커밋되어야 하므로 롤백하지 않는다. */
    @Transactional(noRollbackFor = BusinessException.class)
    public Rotation rotate(String rawToken, ClientInfo client) {
        if (rawToken == null || rawToken.isBlank()) {
            throw new BusinessException(ErrorCode.INVALID_REFRESH_TOKEN);
        }
        Instant now = clock.instant();
        RefreshToken current = refreshTokenRepository.findByTokenHashForUpdate(hash(rawToken))
                .orElseThrow(() -> new BusinessException(ErrorCode.INVALID_REFRESH_TOKEN));

        if (current.getRevokedAt() != null) {
            throw handleReuse(current, now);
        }
        if (!current.isActive(now)) {
            throw new BusinessException(ErrorCode.INVALID_REFRESH_TOKEN);
        }

        current.revoke(now, RevokeReason.ROTATED);
        return new Rotation(current.getUserId(), issue(current.getUserId(), current.getFamilyId(), client));
    }

    @Transactional
    public void revoke(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) return;
        refreshTokenRepository.findByTokenHash(hash(rawToken))
                .ifPresent(t -> t.revoke(clock.instant(), RevokeReason.LOGOUT));
    }

    /** 비밀번호 변경·탈퇴 시 모든 기기의 로그인을 끊는다. */
    @Transactional
    public void revokeAllForUser(Long userId, RevokeReason reason) {
        refreshTokenRepository.revokeAllByUserId(userId, clock.instant(), reason);
    }

    /**
     * 폐기된 토큰 재사용.
     * 회전으로 폐기된 지 grace 이내 → 동시 요청(ROTATED), grace 이후 → 탈취로 보고 family 전체 폐기,
     * 로그아웃·탈취 감지 등 다른 사유로 폐기된 토큰 → 그냥 거절.
     */
    private BusinessException handleReuse(RefreshToken token, Instant now) {
        if (!token.wasRotated()) {
            return new BusinessException(ErrorCode.INVALID_REFRESH_TOKEN);
        }
        Duration sinceRevoked = Duration.between(token.getRevokedAt(), now);
        if (sinceRevoked.compareTo(jwtProperties.refreshReuseGrace()) <= 0) {
            return new BusinessException(ErrorCode.REFRESH_TOKEN_ROTATED);
        }
        int revoked = refreshTokenRepository.revokeFamily(token.getFamilyId(), now, RevokeReason.REUSE_DETECTED);
        log.warn("Refresh token reuse detected: userId={}, family={}, revokedActive={}",
                token.getUserId(), token.getFamilyId(), revoked);
        return new BusinessException(ErrorCode.INVALID_REFRESH_TOKEN);
    }

    private IssuedRefreshToken issue(Long userId, UUID familyId, ClientInfo client) {
        byte[] bytes = new byte[TOKEN_BYTES];
        secureRandom.nextBytes(bytes);
        String raw = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        Instant expiresAt = clock.instant().plus(jwtProperties.refreshTtl());
        refreshTokenRepository.save(RefreshToken.issue(
                userId, hash(raw), familyId, expiresAt, client.userAgent(), client.ipAddress()));
        return new IssuedRefreshToken(raw, expiresAt);
    }

    static String hash(String rawToken) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(rawToken.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }
}
