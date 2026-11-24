package com.sharedledger.domain.auth.service;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.Optional;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.sharedledger.domain.audit.service.AuditLogService;
import com.sharedledger.domain.auth.entity.PasswordResetToken;
import com.sharedledger.domain.auth.oauth.service.SocialAccountService;
import com.sharedledger.domain.auth.entity.RevokeReason;
import com.sharedledger.domain.auth.repository.PasswordResetTokenRepository;
import com.sharedledger.domain.auth.service.PasswordResetMailer.PasswordResetRequested;
import com.sharedledger.domain.user.entity.User;
import com.sharedledger.domain.user.repository.UserRepository;
import com.sharedledger.global.error.BusinessException;
import com.sharedledger.global.error.ErrorCode;
import com.sharedledger.global.security.ratelimit.LoginAttemptService;

import lombok.RequiredArgsConstructor;

/**
 * 비밀번호 재설정 (D-31).
 * <ul>
 *   <li>요청: 가입 여부와 관계없이 같은 응답. 메일은 커밋 후 비동기로 보내 응답 시간으로도 알 수 없게 한다</li>
 *   <li>같은 계정에는 발송 간격(resendAfter)과 시간당 한도(maxPerHour)를 둔다 — 넘으면 조용히 보내지 않는다</li>
 *   <li>재설정: 30분 1회용 토큰. 성공하면 남은 링크·모든 기기의 로그인을 폐기하고 로그인 잠금을 푼다</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
public class PasswordResetService {

    private static final int TOKEN_BYTES = 32;

    private final UserRepository userRepository;
    private final PasswordResetTokenRepository tokenRepository;
    private final RefreshTokenService refreshTokenService;
    private final LoginAttemptService loginAttemptService;
    private final PasswordEncoder passwordEncoder;
    private final AuditLogService auditLogService;
    private final ApplicationEventPublisher events;
    private final EmailVerificationService emailVerificationService;
    private final SocialAccountService socialAccountService;
    private final PasswordResetProperties properties;
    private final Clock clock;
    private final SecureRandom secureRandom = new SecureRandom();

    @Transactional
    public void request(String email, ClientInfo client) {
        Optional<User> found = userRepository.findByEmailAndDeletedAtIsNull(User.normalizeEmail(email))
                .filter(User::isActive);
        if (found.isEmpty()) {
            return;
        }
        User user = found.get();
        Instant now = clock.instant();
        if (tokenRepository.countByUserIdAndCreatedAtAfter(user.getId(), now.minus(properties.resendAfter())) > 0
                || tokenRepository.countByUserIdAndCreatedAtAfter(user.getId(), now.minus(Duration.ofHours(1))) >= properties.maxPerHour()) {
            return;
        }

        byte[] bytes = new byte[TOKEN_BYTES];
        secureRandom.nextBytes(bytes);
        String raw = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        tokenRepository.save(PasswordResetToken.issue(
                user.getId(), RefreshTokenService.hash(raw), now, now.plus(properties.ttl()), client.ipAddress()));
        auditLogService.record(user.getId(), null, "PASSWORD_RESET_REQUESTED", "USER", user.getId(), Map.of());
        events.publishEvent(new PasswordResetRequested(user.getEmail(), user.getNickname(), raw, properties.ttl().toMinutes()));
    }

    @Transactional
    public void confirm(String rawToken, String newPassword, ClientInfo client) {
        Instant now = clock.instant();
        PasswordResetToken token = tokenRepository.findByTokenHashForUpdate(RefreshTokenService.hash(rawToken))
                .filter(t -> t.isUsable(now))
                .orElseThrow(() -> new BusinessException(ErrorCode.PASSWORD_RESET_TOKEN_INVALID));
        User user = userRepository.findById(token.getUserId())
                .filter(User::isActive)
                .orElseThrow(() -> new BusinessException(ErrorCode.PASSWORD_RESET_TOKEN_INVALID));

        token.markUsed(now);
        user.changePasswordHash(passwordEncoder.encode(newPassword));
        auditLogService.record(user.getId(), null, "PASSWORD_RESET", "USER", user.getId(), Map.of());
        String email = user.getEmail();
        boolean reclaimed = !user.isEmailVerified();

        // 아래 벌크 UPDATE 들은 먼저 변경 내용을 flush 한다 (flushAutomatically)
        // 메일로 받은 링크이므로 메일함 주인이다 (D-50). 인증 전 계정이었다면 그동안 붙은 소셜 로그인은 끊는다
        // — 남의 이메일로 먼저 가입해 둔 사람이 소셜 로그인으로 계속 들어오지 못하게
        emailVerificationService.verifiedByMailLink(user);
        if (reclaimed) {
            socialAccountService.removeAllAfterEmailReclaim(user.getId());
        }
        tokenRepository.invalidateAllByUserId(user.getId(), now);
        refreshTokenService.revokeAllForUser(user.getId(), RevokeReason.PASSWORD_CHANGED);
        loginAttemptService.clearAfterPasswordReset(email, client.ipAddress());
    }
}
