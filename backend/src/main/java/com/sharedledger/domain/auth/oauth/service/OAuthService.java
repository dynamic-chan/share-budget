package com.sharedledger.domain.auth.oauth.service;

import java.time.Clock;
import java.util.Map;
import java.util.Optional;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import com.sharedledger.domain.audit.service.AuditLogService;
import com.sharedledger.domain.auth.oauth.client.OAuthClient;
import com.sharedledger.domain.auth.oauth.client.OAuthClient.AccountChoice;
import com.sharedledger.domain.auth.oauth.client.OAuthClient.OAuthClientException;
import com.sharedledger.domain.auth.oauth.client.OAuthClient.SocialProfile;
import com.sharedledger.domain.auth.oauth.client.OAuthClientRegistry;
import com.sharedledger.domain.auth.oauth.client.OAuthProperties;
import com.sharedledger.domain.auth.oauth.dto.OAuthDtos.SignupTicketResponse;
import com.sharedledger.domain.auth.oauth.entity.OAuthProvider;
import com.sharedledger.domain.auth.oauth.entity.UserSocialAccount;
import com.sharedledger.domain.auth.oauth.repository.UserSocialAccountRepository;
import com.sharedledger.domain.auth.oauth.service.OAuthFlowTokens.FlowState;
import com.sharedledger.domain.auth.oauth.service.OAuthFlowTokens.Mode;
import com.sharedledger.domain.auth.oauth.service.OAuthFlowTokens.SignupTicket;
import com.sharedledger.domain.auth.service.AccountRegistrar;
import com.sharedledger.domain.auth.service.EmailVerificationPolicy;
import com.sharedledger.domain.auth.service.ClientInfo;
import com.sharedledger.domain.auth.service.SessionIssuer;
import com.sharedledger.domain.auth.service.SessionIssuer.AuthSession;
import com.sharedledger.domain.user.entity.User;
import com.sharedledger.domain.user.repository.UserRepository;
import com.sharedledger.global.error.BusinessException;
import com.sharedledger.global.error.ErrorCode;

import lombok.extern.slf4j.Slf4j;

/**
 * 간편 로그인 흐름 (D-37·D-38). 인가 코드 + state + PKCE.
 * <ol>
 *   <li>begin: state·code_verifier 를 서명 쿠키에 맡기고 제공자 동의 화면 주소를 만든다</li>
 *   <li>complete(콜백): state 확인 → 코드로 회원 정보 조회 → 연결된 계정이면 로그인, 처음이면 가입 티켓, 연결 요청이면 연결</li>
 *   <li>signup: 가입 티켓 + 닉네임 + 약관 동의로 계정을 만든다</li>
 * </ol>
 * 제공자 API 호출은 DB 트랜잭션 밖에서 한다.
 */
@Slf4j
@Service
public class OAuthService {

    private static final int MAX_NICKNAME = 30;
    private static final int MAX_NEXT = 200;

    private final OAuthClientRegistry registry;
    private final OAuthFlowTokens tokens;
    private final OAuthProperties properties;
    private final UserSocialAccountRepository socialAccountRepository;
    private final UserRepository userRepository;
    private final AccountRegistrar accountRegistrar;
    private final SessionIssuer sessionIssuer;
    private final AuditLogService auditLogService;
    private final Clock clock;
    private final TransactionTemplate tx;
    private final EmailVerificationPolicy emailVerificationPolicy;

    @SuppressWarnings("java:S107")
    public OAuthService(OAuthClientRegistry registry, OAuthFlowTokens tokens, OAuthProperties properties,
                        UserSocialAccountRepository socialAccountRepository, UserRepository userRepository,
                        AccountRegistrar accountRegistrar, SessionIssuer sessionIssuer, AuditLogService auditLogService,
                        Clock clock, PlatformTransactionManager transactionManager,
                        EmailVerificationPolicy emailVerificationPolicy) {
        this.registry = registry;
        this.tokens = tokens;
        this.properties = properties;
        this.socialAccountRepository = socialAccountRepository;
        this.userRepository = userRepository;
        this.accountRegistrar = accountRegistrar;
        this.sessionIssuer = sessionIssuer;
        this.auditLogService = auditLogService;
        this.clock = clock;
        this.tx = new TransactionTemplate(transactionManager);
        this.emailVerificationPolicy = emailVerificationPolicy;
    }

    /** 제공자 동의 화면 주소 + 브라우저에 맡길 흐름 쿠키 값 */
    public record Start(String authorizationUrl, String stateToken) {
    }

    /** 콜백 결과. next = 끝나고 이동할 앱 안 경로 */
    public sealed interface Outcome {
        String next();
    }

    /** providerUserId = 제공자 회원번호 (이 기기에서 다음 로그인 때 그 계정으로 바로 들어가도록 기억) */
    public record LoggedIn(AuthSession session, String providerUserId, String next) implements Outcome {
    }

    public record SignupRequired(String ticket, String next) implements Outcome {
    }

    public record Linked(OAuthProvider provider, String providerUserId, String next) implements Outcome {
    }

    /** 간편 가입 완료 */
    public record SignedUp(AuthSession session, OAuthProvider provider, String providerUserId) {
    }

    public record Failed(ErrorCode code, String next) implements Outcome {
    }

    // ------------------------------------------------------------------ 1. 시작

    /**
     * @param userId LINK 일 때 로그인한 사용자 (LOGIN 이면 null)
     * @param choice 계정 선택 방식 (LINK 는 항상 계정 선택 화면 — 지금 로그인한 것과 다른 계정을 고를 수 있게)
     */
    public Start begin(OAuthProvider provider, Mode mode, Long userId, String next, AccountChoice choice) {
        OAuthClient client = registry.find(provider)
                .orElseThrow(() -> new BusinessException(ErrorCode.OAUTH_PROVIDER_DISABLED));
        String state = OAuthFlowTokens.randomToken();
        String verifier = OAuthFlowTokens.randomToken();
        String url = client.authorizationUrl(state, OAuthFlowTokens.codeChallenge(verifier), redirectUri(provider),
                mode == Mode.LINK ? AccountChoice.CHOOSE : choice);
        String defaultNext = mode == Mode.LINK ? "/settings" : "/";
        FlowState flow = new FlowState(provider, state, verifier, mode, userId, safeNext(next, defaultNext));
        return new Start(url, tokens.encode(flow));
    }

    // ------------------------------------------------------------------ 2. 콜백

    public Outcome complete(OAuthProvider provider, String code, String stateParam, String providerError,
                            String stateToken, ClientInfo client) {
        Optional<FlowState> decoded = tokens.decodeState(stateToken);
        if (decoded.isEmpty() || decoded.get().provider() != provider
                || !OAuthFlowTokens.sameToken(decoded.get().state(), stateParam)) {
            return new Failed(ErrorCode.OAUTH_STATE_INVALID, decoded.map(FlowState::next).orElse("/"));
        }
        FlowState flow = decoded.get();
        if (providerError != null || code == null || code.isBlank()) {
            return new Failed(ErrorCode.OAUTH_CANCELLED, flow.next());
        }
        Optional<OAuthClient> oauthClient = registry.find(provider);
        if (oauthClient.isEmpty()) {
            return new Failed(ErrorCode.OAUTH_PROVIDER_DISABLED, flow.next());
        }

        SocialProfile profile;
        try {
            profile = oauthClient.get().fetchProfile(code, flow.codeVerifier(), redirectUri(provider));
        } catch (OAuthClientException e) {
            log.warn("간편 로그인 제공자 오류: provider={}, reason={}", provider, e.getMessage());
            return new Failed(ErrorCode.OAUTH_PROVIDER_ERROR, flow.next());
        }

        try {
            return tx.execute(status -> flow.mode() == Mode.LINK
                    ? link(flow, profile)
                    : loginOrSignupTicket(flow, profile, client));
        } catch (DataIntegrityViolationException e) {
            // 같은 소셜 계정을 동시에 연결한 경우 (uk_user_social_accounts_*)
            return new Failed(ErrorCode.OAUTH_ALREADY_LINKED, flow.next());
        }
    }

    private Outcome loginOrSignupTicket(FlowState flow, SocialProfile profile, ClientInfo client) {
        Optional<UserSocialAccount> linked =
                socialAccountRepository.findByProviderAndProviderUserId(flow.provider(), profile.providerUserId());
        if (linked.isPresent()) {
            User user = linked.get().getUser();
            if (!user.isActive()) {
                return new Failed(ErrorCode.OAUTH_STATE_INVALID, flow.next());
            }
            user.recordLogin(clock.instant());
            return new LoggedIn(sessionIssuer.start(user, client), profile.providerUserId(), flow.next());
        }

        // 처음 온 사람. 확인된 이메일이 이미 다른 계정 것이면 자동으로 합치지 않는다 (D-37)
        String email = User.normalizeEmail(profile.verifiedEmail());
        if (email != null && userRepository.existsByEmailAndDeletedAtIsNull(email)) {
            return new Failed(ErrorCode.OAUTH_EMAIL_IN_USE, flow.next());
        }
        SignupTicket ticket = new SignupTicket(flow.provider(), profile.providerUserId(), email,
                trimNickname(profile.nickname()), flow.next());
        return new SignupRequired(tokens.encode(ticket), flow.next());
    }

    private Outcome link(FlowState flow, SocialProfile profile) {
        Optional<User> user = Optional.ofNullable(flow.userId())
                .flatMap(userRepository::findById)
                .filter(User::isActive)
                // 이메일 인증 전 계정에는 소셜 로그인을 붙이지 않는다 (D-50 — 시작 API 도 막혀 있다)
                .filter(emailVerificationPolicy::isSatisfiedBy);
        if (user.isEmpty()) {
            return new Failed(ErrorCode.OAUTH_STATE_INVALID, flow.next());
        }
        Long userId = user.get().getId();

        Optional<UserSocialAccount> existing =
                socialAccountRepository.findByProviderAndProviderUserId(flow.provider(), profile.providerUserId());
        if (existing.isPresent()) {
            return existing.get().getUser().getId().equals(userId)
                    ? new Linked(flow.provider(), profile.providerUserId(), flow.next())   // 이미 내 계정에 연결됨
                    : new Failed(ErrorCode.OAUTH_ALREADY_LINKED, flow.next());
        }
        if (socialAccountRepository.existsByUserIdAndProvider(userId, flow.provider())) {
            return new Failed(ErrorCode.OAUTH_PROVIDER_ALREADY_LINKED, flow.next());
        }

        socialAccountRepository.saveAndFlush(UserSocialAccount.link(user.get(), flow.provider(),
                profile.providerUserId(), profile.verifiedEmail(), clock.instant()));
        auditLogService.record(userId, null, "SOCIAL_LINKED", "USER", userId, Map.of("provider", flow.provider().name()));
        return new Linked(flow.provider(), profile.providerUserId(), flow.next());
    }

    // ------------------------------------------------------------------ 3. 가입

    @Transactional(readOnly = true)
    public SignupTicketResponse ticketInfo(String ticketToken) {
        SignupTicket ticket = requireTicket(ticketToken);
        return new SignupTicketResponse(ticket.provider().pathName(), ticket.provider().label(),
                ticket.verifiedEmail(), ticket.nickname(), ticket.next());
    }

    /**
     * 처음 온 사람의 가입 (핵심 정책 1: 개인 가계부 자동 생성, D-32: 약관 동의 기록).
     * 같은 티켓을 두 번 써도 (provider, provider_user_id) 유일 제약으로 계정은 하나만 생긴다.
     */
    @Transactional
    public SignedUp signup(String ticketToken, String nickname, ClientInfo client) {
        SignupTicket ticket = requireTicket(ticketToken);
        if (socialAccountRepository.findByProviderAndProviderUserId(ticket.provider(), ticket.providerUserId()).isPresent()) {
            throw new BusinessException(ErrorCode.OAUTH_ALREADY_LINKED);
        }
        if (ticket.verifiedEmail() != null && userRepository.existsByEmailAndDeletedAtIsNull(ticket.verifiedEmail())) {
            throw new BusinessException(ErrorCode.OAUTH_EMAIL_IN_USE);
        }

        User user = User.createSocial(ticket.verifiedEmail(), nickname.trim(), clock.instant());
        accountRegistrar.register(user, Map.of("provider", ticket.provider().name()));
        socialAccountRepository.saveAndFlush(UserSocialAccount.link(user, ticket.provider(), ticket.providerUserId(),
                ticket.verifiedEmail(), clock.instant()));
        user.recordLogin(clock.instant());
        return new SignedUp(sessionIssuer.start(user, client), ticket.provider(), ticket.providerUserId());
    }

    private SignupTicket requireTicket(String ticketToken) {
        return tokens.decodeTicket(ticketToken)
                .orElseThrow(() -> new BusinessException(ErrorCode.OAUTH_SIGNUP_EXPIRED));
    }

    // ------------------------------------------------------------------ 보조

    private String redirectUri(OAuthProvider provider) {
        return properties.redirectUri(provider.pathName());
    }

    /**
     * 완료 후 이동할 경로는 앱 안의 상대 경로만 허용한다 (열린 리다이렉트 방지).
     * "/books/1" 은 허용, "//evil.com"·"https://..."·"/\evil" 은 기본값으로 바꾼다.
     */
    static String safeNext(String next, String fallback) {
        if (next == null || next.isBlank() || next.length() > MAX_NEXT) return fallback;
        if (!next.startsWith("/") || next.startsWith("//") || next.contains("\\")) return fallback;
        for (char c : next.toCharArray()) {
            if (Character.isISOControl(c)) return fallback;
        }
        return next;
    }

    private static String trimNickname(String nickname) {
        if (nickname == null || nickname.isBlank()) return null;
        String trimmed = nickname.trim();
        return trimmed.length() <= MAX_NICKNAME ? trimmed : trimmed.substring(0, MAX_NICKNAME);
    }
}
