package com.sharedledger.domain.auth.service;

import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.sharedledger.domain.audit.service.AuditLogService;
import com.sharedledger.domain.auth.entity.RevokeReason;
import com.sharedledger.domain.auth.dto.EmailAvailabilityResponse;
import com.sharedledger.domain.auth.dto.LoginRequest;
import com.sharedledger.domain.auth.dto.SignupRequest;
import com.sharedledger.domain.auth.service.SessionIssuer.AuthSession;
import com.sharedledger.domain.book.entity.Book;
import com.sharedledger.domain.book.entity.BookMember;
import com.sharedledger.domain.book.repository.BookMemberRepository;
import com.sharedledger.domain.book.repository.BookRepository;
import com.sharedledger.domain.user.entity.LegalTerms;
import com.sharedledger.domain.user.entity.User;
import com.sharedledger.domain.user.entity.UserSetting;
import com.sharedledger.domain.user.repository.UserRepository;
import com.sharedledger.domain.user.repository.UserSettingRepository;
import com.sharedledger.global.error.BusinessException;
import com.sharedledger.global.error.ErrorCode;
import com.sharedledger.global.security.ratelimit.LoginAttemptService;

/** 회원가입·로그인·토큰 재발급·로그아웃 */
@Service
public class AuthService {

    private final UserRepository userRepository;
    private final UserSettingRepository userSettingRepository;
    private final BookRepository bookRepository;
    private final BookMemberRepository bookMemberRepository;
    private final PasswordEncoder passwordEncoder;
    private final RefreshTokenService refreshTokenService;
    private final SessionIssuer sessionIssuer;
    private final AuditLogService auditLogService;
    private final Clock clock;
    private final LoginAttemptService loginAttemptService;

    /** 존재하지 않는 이메일로 로그인해도 BCrypt 비교 시간을 같게 만들어 가입 여부를 숨긴다. */
    private final String dummyPasswordHash;

    @SuppressWarnings("java:S107")
    public AuthService(UserRepository userRepository, UserSettingRepository userSettingRepository,
                       BookRepository bookRepository, BookMemberRepository bookMemberRepository,
                       PasswordEncoder passwordEncoder, RefreshTokenService refreshTokenService,
                       SessionIssuer sessionIssuer, AuditLogService auditLogService, Clock clock,
                       LoginAttemptService loginAttemptService) {
        this.userRepository = userRepository;
        this.userSettingRepository = userSettingRepository;
        this.bookRepository = bookRepository;
        this.bookMemberRepository = bookMemberRepository;
        this.passwordEncoder = passwordEncoder;
        this.refreshTokenService = refreshTokenService;
        this.sessionIssuer = sessionIssuer;
        this.auditLogService = auditLogService;
        this.clock = clock;
        this.loginAttemptService = loginAttemptService;
        this.dummyPasswordHash = passwordEncoder.encode("timing-equalizer-not-a-real-password");
    }

    /**
     * 회원가입 = 사용자 + 개인 가계부(원본 4-1) + 개인 가계부 ADMIN 구성원 + 기본 설정을 한 트랜잭션으로 만든다.
     * 가입 후 바로 로그인 상태가 되도록 세션을 발급한다.
     */
    @Transactional
    public AuthSession signup(SignupRequest request, ClientInfo client) {
        String email = User.normalizeEmail(request.email());
        if (userRepository.existsByEmailAndDeletedAtIsNull(email)) {
            throw new BusinessException(ErrorCode.DUPLICATE_EMAIL);
        }

        User user = User.create(email, passwordEncoder.encode(request.password()), request.nickname().trim());
        user.agreeToTerms(LegalTerms.CURRENT_VERSION, clock.instant());
        try {
            userRepository.saveAndFlush(user);
        } catch (DataIntegrityViolationException e) {
            // 동시에 같은 이메일로 가입한 경우 (uk_users_email)
            throw new BusinessException(ErrorCode.DUPLICATE_EMAIL);
        }

        Instant now = clock.instant();
        Book personalBook = bookRepository.save(Book.personal(user));
        bookMemberRepository.save(BookMember.owner(personalBook, user, now));
        UserSetting setting = UserSetting.defaults(user.getId());
        setting.changeDefaultBook(personalBook.getId());
        userSettingRepository.save(setting);

        auditLogService.record(user.getId(), personalBook.getId(), "USER_SIGNED_UP", "USER", user.getId(), Map.of());
        return sessionIssuer.start(user, client);
    }

    @Transactional(readOnly = true)
    public EmailAvailabilityResponse checkEmail(String email) {
        String normalized = User.normalizeEmail(email);
        return new EmailAvailabilityResponse(normalized, !userRepository.existsByEmailAndDeletedAtIsNull(normalized));
    }

    /**
     * 로그인. 실패가 반복되면 일시 잠금 (D-29): 잠금 확인 → 비밀번호 확인 → 실패·성공 기록.
     */
    @Transactional
    public AuthSession login(LoginRequest request, ClientInfo client) {
        String email = User.normalizeEmail(request.email());
        loginAttemptService.checkAllowed(email, client.ipAddress());

        Optional<User> found = userRepository.findByEmailAndDeletedAtIsNull(email);
        String hash = found.map(User::getPasswordHash).orElse(dummyPasswordHash);
        boolean passwordMatches = passwordEncoder.matches(request.password(), hash);

        Optional<User> authenticated = found.filter(u -> passwordMatches && u.isActive());
        if (authenticated.isEmpty()) {
            loginAttemptService.recordFailure(email, client.ipAddress());
            throw new BusinessException(ErrorCode.INVALID_CREDENTIALS);
        }
        loginAttemptService.recordSuccess(email, client.ipAddress());
        User user = authenticated.get();
        user.recordLogin(clock.instant());
        return sessionIssuer.start(user, client);
    }

    /**
     * Refresh Token 회전. 트랜잭션을 걸지 않는다: 재사용 감지로 인한 family 폐기는
     * {@link RefreshTokenService#rotate} 의 트랜잭션에서 예외와 함께 커밋되어야 한다.
     */
    public AuthSession refresh(String rawRefreshToken, ClientInfo client) {
        RefreshTokenService.Rotation rotation = refreshTokenService.rotate(rawRefreshToken, client);
        User user = userRepository.findById(rotation.userId())
                .filter(User::isActive)
                .orElseThrow(() -> {
                    refreshTokenService.revokeAllForUser(rotation.userId(), RevokeReason.ACCOUNT_INACTIVE);
                    return new BusinessException(ErrorCode.INVALID_REFRESH_TOKEN);
                });
        return sessionIssuer.withRefreshToken(user, rotation.token());
    }

    public void logout(String rawRefreshToken) {
        refreshTokenService.revoke(rawRefreshToken);
    }
}
