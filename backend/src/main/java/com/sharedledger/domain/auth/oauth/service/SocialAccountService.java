package com.sharedledger.domain.auth.oauth.service;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.sharedledger.domain.audit.service.AuditLogService;
import com.sharedledger.domain.auth.oauth.client.OAuthClientRegistry;
import com.sharedledger.domain.auth.oauth.dto.OAuthDtos.LoginMethodsResponse;
import com.sharedledger.domain.auth.oauth.dto.OAuthDtos.SocialAccountResponse;
import com.sharedledger.domain.auth.oauth.entity.OAuthProvider;
import com.sharedledger.domain.auth.oauth.entity.UserSocialAccount;
import com.sharedledger.domain.auth.oauth.repository.UserSocialAccountRepository;
import com.sharedledger.domain.auth.oauth.service.SocialUnlinker.SocialUnlinkRequested;
import com.sharedledger.domain.user.entity.User;
import com.sharedledger.domain.user.service.UserReader;
import com.sharedledger.global.error.BusinessException;
import com.sharedledger.global.error.ErrorCode;

import lombok.RequiredArgsConstructor;

/** 설정 > 로그인 수단: 연결 목록·해제, 탈퇴 시 정리 (D-37) */
@Service
@RequiredArgsConstructor
public class SocialAccountService {

    private final UserSocialAccountRepository repository;
    private final OAuthClientRegistry registry;
    private final UserReader userReader;
    private final AuditLogService auditLogService;
    private final ApplicationEventPublisher events;

    @Transactional(readOnly = true)
    public LoginMethodsResponse loginMethods(Long userId) {
        User user = userReader.getActiveUser(userId);
        Map<OAuthProvider, UserSocialAccount> linked = new EnumMap<>(OAuthProvider.class);
        repository.findByUserIdOrderByLinkedAtAsc(userId).forEach(a -> linked.put(a.getProvider(), a));

        List<SocialAccountResponse> providers = new ArrayList<>();
        for (OAuthProvider provider : OAuthProvider.values()) {
            UserSocialAccount account = linked.get(provider);
            boolean enabled = registry.find(provider).isPresent();
            if (account == null && !enabled) continue; // 꺼져 있고 연결도 없는 제공자는 숨긴다
            providers.add(new SocialAccountResponse(provider.pathName(), provider.label(), enabled, account != null,
                    account == null ? null : account.getEmail(), account == null ? null : account.getLinkedAt()));
        }
        return new LoginMethodsResponse(user.hasPassword(), user.getEmail(), providers);
    }

    /** 연결 해제. 이메일·비밀번호 로그인을 쓸 수 없고 이것이 마지막 로그인 수단이면 막는다 */
    @Transactional
    public void unlink(Long userId, OAuthProvider provider) {
        User user = userReader.getActiveUser(userId);
        UserSocialAccount account = repository.findByUserIdAndProvider(userId, provider)
                .orElseThrow(() -> new BusinessException(ErrorCode.SOCIAL_ACCOUNT_NOT_FOUND));
        boolean canUsePassword = user.hasPassword() && user.getEmail() != null;
        if (!canUsePassword && repository.countByUserId(userId) <= 1) {
            throw new BusinessException(ErrorCode.LAST_LOGIN_METHOD);
        }
        repository.delete(account);
        auditLogService.record(userId, null, "SOCIAL_UNLINKED", "USER", userId, Map.of("provider", provider.name()));
        events.publishEvent(new SocialUnlinkRequested(provider, account.getProviderUserId()));
    }

    /** 회원 탈퇴: 회원번호(개인정보)를 지우고 제공자 쪽 연결도 끊는다. 탈퇴 트랜잭션 안에서 호출 */
    @Transactional
    public void removeAllForWithdrawal(Long userId) {
        removeAll(userId);
    }

    /**
     * 인증 전 계정을 메일함 주인이 비밀번호 재설정으로 되찾았다 (D-50).
     * 인증 전에 연결된 소셜 로그인은 이메일 주인이 아닌 사람이 붙였을 수 있으므로 모두 끊는다. 재설정 트랜잭션 안에서 호출
     */
    @Transactional
    public void removeAllAfterEmailReclaim(Long userId) {
        List<UserSocialAccount> removed = removeAll(userId);
        if (!removed.isEmpty()) {
            auditLogService.record(userId, null, "SOCIAL_UNLINKED_ON_RECLAIM", "USER", userId,
                    Map.of("providers", removed.stream().map(a -> a.getProvider().name()).toList()));
        }
    }

    private List<UserSocialAccount> removeAll(Long userId) {
        List<UserSocialAccount> accounts = repository.findByUserIdOrderByLinkedAtAsc(userId);
        repository.deleteAll(accounts);
        accounts.forEach(a -> events.publishEvent(new SocialUnlinkRequested(a.getProvider(), a.getProviderUserId())));
        return accounts;
    }
}
