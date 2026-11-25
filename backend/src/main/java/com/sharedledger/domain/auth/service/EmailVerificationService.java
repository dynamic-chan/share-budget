package com.sharedledger.domain.auth.service;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.Optional;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.sharedledger.domain.audit.service.AuditLogService;
import com.sharedledger.domain.auth.entity.EmailVerificationToken;
import com.sharedledger.domain.auth.repository.EmailVerificationTokenRepository;
import com.sharedledger.domain.auth.service.EmailVerificationMailer.EmailVerificationRequested;
import com.sharedledger.domain.auth.service.EmailVerificationMailer.Kind;
import com.sharedledger.domain.user.entity.User;
import com.sharedledger.domain.user.repository.UserRepository;
import com.sharedledger.domain.user.service.UserReader;
import com.sharedledger.global.error.BusinessException;
import com.sharedledger.global.error.ErrorCode;
import com.sharedledger.global.error.TooManyRequestsException;

import lombok.RequiredArgsConstructor;

/**
 * 가입 이메일 인증 (D-50).
 * <ul>
 *   <li>이메일로 가입하면 인증 메일을 보낸다. 인증 전에는 로그인은 되지만 인증 화면(내 정보·다시 보내기·로그아웃·탈퇴)만 쓸 수 있다</li>
 *   <li>인증 전 계정으로 로그인하면 (발송 간격·한도 안이 아니면) 메일을 보낸다 — 이 기능 전에 가입한 계정도 한 번 인증하도록</li>
 *   <li>링크: 24시간 1회용 토큰. 인증되면 남은 링크는 모두 폐기</li>
 *   <li>다시 보내기는 발송 간격(resendAfter)·시간당 한도(maxPerHour)를 넘으면 429 와 기다릴 시간을 알려 준다</li>
 *   <li>이메일 가입 계정은 가입 후 retention(7일) 안에 인증하지 않으면 지운다. 기한 remindBefore(2일) 전에 마지막 안내를 보낸다 (D-53)</li>
 *   <li>이 기능 전에 가입한 미인증 계정은 지우지 않고, 인증 요청 메일만 한 번 보낸다 (D-53)</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
public class EmailVerificationService {

    private static final int TOKEN_BYTES = 32;
    private static final Duration HOUR = Duration.ofHours(1);

    private final UserRepository userRepository;
    private final UserReader userReader;
    private final EmailVerificationTokenRepository tokenRepository;
    private final EmailVerificationPolicy policy;
    private final AuditLogService auditLogService;
    private final ApplicationEventPublisher events;
    private final EmailVerificationProperties properties;
    private final Clock clock;
    private final SecureRandom secureRandom = new SecureRandom();

    /** 이메일 가입 직후 (가입 트랜잭션 안). 인증을 받지 않는 환경이면 바로 인증된 것으로 기록한다 */
    @Transactional(propagation = Propagation.MANDATORY)
    public void startForNewUser(User user, ClientInfo client) {
        if (!policy.isRequired()) {
            user.markEmailVerified(clock.instant());
            return;
        }
        user.startVerificationPeriod(clock.instant().plus(properties.retention()));
        issue(user, client, Kind.VERIFY);
    }

    /** 인증 전 계정의 로그인 (로그인 트랜잭션 안). 발송 간격·한도 안이면 조용히 넘어간다 */
    @Transactional(propagation = Propagation.MANDATORY)
    public void sendIfDue(User user, ClientInfo client) {
        if (policy.isSatisfiedBy(user) || user.getEmail() == null || waitBeforeResend(user.getId()).isPresent()) {
            return;
        }
        issue(user, client, Kind.VERIFY);
    }

    /** 인증 화면의 "다시 보내기". 이미 인증했으면 아무것도 하지 않는다 */
    @Transactional
    public void resend(Long userId, ClientInfo client) {
        User user = userReader.getActiveUser(userId);
        if (policy.isSatisfiedBy(user) || user.getEmail() == null) {
            return;
        }
        Optional<Duration> wait = waitBeforeResend(userId);
        if (wait.isPresent()) {
            throw new TooManyRequestsException(ErrorCode.EMAIL_VERIFICATION_TOO_SOON, wait.get());
        }
        issue(user, client, Kind.VERIFY);
    }

    /** 메일 링크로 인증. 로그인하지 않은 브라우저에서도 열 수 있다 */
    @Transactional
    public void confirm(String rawToken) {
        Instant now = clock.instant();
        EmailVerificationToken token = tokenRepository.findByTokenHashForUpdate(RefreshTokenService.hash(rawToken))
                .filter(t -> t.isUsable(now))
                .orElseThrow(() -> new BusinessException(ErrorCode.EMAIL_VERIFICATION_TOKEN_INVALID));
        User user = userRepository.findById(token.getUserId())
                .filter(User::isActive)
                .orElseThrow(() -> new BusinessException(ErrorCode.EMAIL_VERIFICATION_TOKEN_INVALID));

        token.markUsed(now);
        user.markEmailVerified(now);
        auditLogService.record(user.getId(), null, "EMAIL_VERIFIED", "USER", user.getId(), Map.of());
        // 벌크 UPDATE 는 먼저 변경 내용을 flush 한다 (flushAutomatically)
        tokenRepository.invalidateAllByUserId(user.getId(), now);
    }

    /** 메일로 받은 비밀번호 재설정 링크로 새 비밀번호를 정했다 — 메일함 주인임이 확인됐다 (재설정 트랜잭션 안) */
    @Transactional(propagation = Propagation.MANDATORY)
    public void verifiedByMailLink(User user) {
        Instant now = clock.instant();
        user.markEmailVerified(now);
        tokenRepository.invalidateAllByUserId(user.getId(), now);
    }

    /**
     * 정리 작업의 인증 안내 (D-53). 계정마다 한 번만 보낸다 — 새 링크를 담는다.
     * <ul>
     *   <li>인증 기한이 있는 계정(새 가입): 기한 remindBefore 전부터 기한 전까지 마지막 안내</li>
     *   <li>기한이 없는 계정(이 기능 전 가입): 인증 요청. 계정은 지우지 않는다</li>
     * </ul>
     * 그 사이 인증했거나 이미 보냈거나 아직 때가 아니면 보내지 않는다.
     *
     * @return 보냈으면 true
     */
    @Transactional
    public boolean remindUnverified(Long userId) {
        Instant now = clock.instant();
        User user = userRepository.findById(userId).filter(User::isActive).orElse(null);
        if (user == null || !policy.isRequired() || user.isEmailVerified() || user.getEmail() == null
                || user.getEmailVerificationRemindedAt() != null) {
            return false;
        }
        Instant deadline = user.pendingVerificationDeadline();
        if (deadline != null && (!now.isBefore(deadline) || now.isBefore(deadline.minus(properties.remindBefore())))) {
            return false;
        }
        user.markVerificationReminded(now);
        issue(user, ClientInfo.unknown(), deadline == null ? Kind.EXISTING_ACCOUNT_NOTICE : Kind.FINAL_REMINDER);
        return true;
    }

    /** 다시 보내려면 기다려야 하는 시간. 바로 보낼 수 있으면 empty */
    private Optional<Duration> waitBeforeResend(Long userId) {
        Instant now = clock.instant();
        Optional<Instant> intervalEnd = tokenRepository.findFirstByUserIdOrderByCreatedAtDesc(userId)
                .map(t -> t.getCreatedAt().plus(properties.resendAfter()))
                .filter(now::isBefore);
        if (intervalEnd.isPresent()) {
            return Optional.of(Duration.between(now, intervalEnd.get()));
        }
        Instant hourAgo = now.minus(HOUR);
        if (tokenRepository.countByUserIdAndCreatedAtAfter(userId, hourAgo) < properties.maxPerHour()) {
            return Optional.empty();
        }
        // 한 시간 안의 가장 오래된 발송이 한 시간을 넘기면 다시 보낼 수 있다
        return tokenRepository.findFirstByUserIdAndCreatedAtAfterOrderByCreatedAtAsc(userId, hourAgo)
                .map(t -> Duration.between(now, t.getCreatedAt().plus(HOUR)))
                .or(() -> Optional.of(properties.resendAfter()));
    }

    private void issue(User user, ClientInfo client, Kind kind) {
        Instant now = clock.instant();
        byte[] bytes = new byte[TOKEN_BYTES];
        secureRandom.nextBytes(bytes);
        String raw = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        tokenRepository.save(EmailVerificationToken.issue(
                user.getId(), RefreshTokenService.hash(raw), now, now.plus(properties.ttl()), client.ipAddress()));
        auditLogService.record(user.getId(), null, "EMAIL_VERIFICATION_SENT", "USER", user.getId(), Map.of());
        events.publishEvent(new EmailVerificationRequested(user.getEmail(), user.getNickname(), raw, properties.ttl().toHours(),
                kind, user.pendingVerificationDeadline()));
    }
}
