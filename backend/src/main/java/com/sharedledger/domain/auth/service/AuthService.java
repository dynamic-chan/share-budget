package com.sharedledger.domain.auth.service;

import java.time.Clock;
import java.util.Map;
import java.util.Optional;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.sharedledger.domain.auth.entity.RevokeReason;
import com.sharedledger.domain.auth.dto.EmailAvailabilityResponse;
import com.sharedledger.domain.auth.dto.LoginRequest;
import com.sharedledger.domain.auth.dto.SignupRequest;
import com.sharedledger.domain.auth.service.SessionIssuer.AuthSession;
import com.sharedledger.domain.user.entity.User;
import com.sharedledger.domain.user.repository.UserRepository;
import com.sharedledger.global.error.BusinessException;
import com.sharedledger.global.error.ErrorCode;
import com.sharedledger.global.security.ratelimit.LoginAttemptService;

/** 회원가입·로그인·토큰 재발급·로그아웃 */
@Service
public class AuthService {

    private final UserRepository userRepository;
    private final AccountRegistrar accountRegistrar;
    private final PasswordEncoder passwordEncoder;
    private final RefreshTokenService refreshTokenService;
    private final SessionIssuer sessionIssuer;
    private final Clock clock;
    private final LoginAttemptService loginAttemptService;
    private final EmailVerificationService emailVerificationService;

    /** 존재하지 않는 이메일로 로그인해도 BCrypt 비교 시간을 같게 만들어 가입 여부를 숨긴다. */
    private final String dummyPasswordHash;

    public AuthService(UserRepository userRepository, AccountRegistrar accountRegistrar, PasswordEncoder passwordEncoder,
                       RefreshTokenService refreshTokenService, SessionIssuer sessionIssuer, Clock clock,
                       LoginAttemptService loginAttemptService, EmailVerificationService emailVerificationService) {
        this.userRepository = userRepository;
        this.accountRegistrar = accountRegistrar;
        this.passwordEncoder = passwordEncoder;
        this.refreshTokenService = refreshTokenService;
        this.sessionIssuer = sessionIssuer;
        this.clock = clock;
        this.loginAttemptService = loginAttemptService;
        this.emailVerificationService = emailVerificationService;
        this.dummyPasswordHash = passwordEncoder.encode("timing-equalizer-not-a-real-password");
    }

    /**
     * 회원가입 = 사용자 + 개인 가계부(원본 4-1) + 개인 가계부 ADMIN 구성원 + 기본 설정을 한 트랜잭션으로 만든다 ({@link AccountRegistrar}).
     * 가입 후 바로 로그인 상태가 되도록 세션을 발급하고, 이메일 인증 메일을 보낸다 (D-50 — 인증 전에는 인증 화면만 쓸 수 있다).
     */
    @Transactional
    public AuthSession signup(SignupRequest request, ClientInfo client) {
        String email = User.normalizeEmail(request.email());
        if (userRepository.existsByEmailAndDeletedAtIsNull(email)) {
            throw new BusinessException(ErrorCode.DUPLICATE_EMAIL);
        }

        User user = User.create(email, passwordEncoder.encode(request.password()), request.nickname().trim());
        accountRegistrar.register(user, Map.of());
        emailVerificationService.startForNewUser(user, client);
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
        // 비밀번호가 없는 소셜 전용 계정도 같은 시간이 걸리도록 더미 해시와 비교하고, 결과와 관계없이 실패시킨다
        String hash = found.map(User::getPasswordHash).orElse(dummyPasswordHash);
        boolean passwordMatches = passwordEncoder.matches(request.password(), hash);

        Optional<User> authenticated = found.filter(u -> u.hasPassword() && passwordMatches && u.isActive());
        if (authenticated.isEmpty()) {
            loginAttemptService.recordFailure(email, client.ipAddress());
            throw new BusinessException(ErrorCode.INVALID_CREDENTIALS);
        }
        loginAttemptService.recordSuccess(email, client.ipAddress());
        User user = authenticated.get();
        user.recordLogin(clock.instant());
        // 인증 전 계정(이 기능 전에 가입한 계정 포함)이면 인증 메일을 보낸다 (발송 간격 안이면 생략)
        emailVerificationService.sendIfDue(user, client);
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
