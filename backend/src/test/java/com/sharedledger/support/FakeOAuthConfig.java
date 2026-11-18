package com.sharedledger.support;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.web.util.UriComponentsBuilder;

import com.sharedledger.domain.auth.oauth.client.OAuthClient;
import com.sharedledger.domain.auth.oauth.entity.OAuthProvider;
import com.sharedledger.domain.auth.oauth.service.OAuthFlowTokens;

/**
 * 테스트용 가짜 제공자 (카카오·구글). 실제 키는 테스트 설정에 없으므로 진짜 클라이언트는 꺼지고 이것만 쓰인다.
 * 인가 코드마다 돌려줄 회원 정보를 미리 등록하고, PKCE(code_challenge ↔ code_verifier)를 실제처럼 검사한다.
 */
@TestConfiguration(proxyBeanMethods = false)
public class FakeOAuthConfig {

    @Bean
    public FakeOAuthClient fakeKakao() {
        return new FakeOAuthClient(OAuthProvider.KAKAO);
    }

    @Bean
    public FakeOAuthClient fakeGoogle() {
        return new FakeOAuthClient(OAuthProvider.GOOGLE);
    }

    public static class FakeOAuthClient implements OAuthClient {

        private final OAuthProvider provider;
        /** state → code_challenge (동의 화면을 연 요청) */
        private final Map<String, String> challenges = new ConcurrentHashMap<>();
        /** 인가 코드 → (state, 회원 정보) */
        private final Map<String, Grant> grants = new ConcurrentHashMap<>();
        private final List<String> unlinked = new CopyOnWriteArrayList<>();

        private record Grant(String state, SocialProfile profile) {
        }

        public FakeOAuthClient(OAuthProvider provider) {
            this.provider = provider;
        }

        /** 사용자가 동의 화면에서 동의했다고 치고, 콜백에 실릴 인가 코드를 만든다 */
        public String approve(String state, SocialProfile profile) {
            String code = "code-" + OAuthFlowTokens.randomToken();
            grants.put(code, new Grant(state, profile));
            return code;
        }

        public List<String> unlinked() {
            return unlinked;
        }

        @Override
        public OAuthProvider provider() {
            return provider;
        }

        @Override
        public boolean isConfigured() {
            return true;
        }

        /** 구글처럼 이 기기에서 로그인했던 계정을 기억한다 (카카오는 기억하지 않음) */
        @Override
        public boolean remembersAccount() {
            return provider == OAuthProvider.GOOGLE;
        }

        @Override
        public String authorizationUrl(String state, String codeChallenge, String redirectUri, AccountChoice choice) {
            challenges.put(state, codeChallenge);
            UriComponentsBuilder builder = UriComponentsBuilder.fromUriString("https://fake-" + provider.pathName() + ".example/authorize")
                    .queryParam("state", state)
                    .queryParam("redirect_uri", redirectUri);
            if (choice.chooseAccount()) builder.queryParam("prompt", "select_account");
            else if (choice.loginHint() != null) builder.queryParam("login_hint", choice.loginHint());
            return builder.encode().toUriString();
        }

        @Override
        public SocialProfile fetchProfile(String code, String codeVerifier, String redirectUri) {
            Grant grant = grants.remove(code); // 인가 코드는 한 번만
            if (grant == null) throw new OAuthClientException("알 수 없는 코드");
            String challenge = challenges.get(grant.state());
            if (challenge == null || !challenge.equals(OAuthFlowTokens.codeChallenge(codeVerifier))) {
                throw new OAuthClientException("PKCE 불일치");
            }
            return grant.profile();
        }

        @Override
        public void unlink(String providerUserId) {
            unlinked.add(providerUserId);
        }
    }
}
