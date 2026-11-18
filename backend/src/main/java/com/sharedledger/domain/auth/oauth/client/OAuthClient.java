package com.sharedledger.domain.auth.oauth.client;

import com.sharedledger.domain.auth.oauth.entity.OAuthProvider;

/**
 * 제공자별 OAuth 2.0 인가 코드 + PKCE 처리. 제공자 토큰은 프로필 확인에만 쓰고 버린다(저장하지 않음).
 */
public interface OAuthClient {

    OAuthProvider provider();

    /** 키가 설정되어 사용할 수 있는지 */
    boolean isConfigured();

    /** 제공자 동의 화면 주소 */
    String authorizationUrl(String state, String codeChallenge, String redirectUri, AccountChoice choice);

    /**
     * 이 기기에서 마지막으로 로그인한 제공자 계정을 기억해 다음 로그인 때 그 계정으로 바로 들어가게 할 수 있는지
     * (구글 login_hint). true 면 로그인·가입·연결이 끝날 때 회원번호를 HttpOnly 쿠키로 기억한다.
     */
    default boolean remembersAccount() {
        return false;
    }

    /**
     * 동의 화면에서 계정을 고르는 방식.
     *
     * @param loginHint     이 계정으로 바로 (제공자 회원번호, 없으면 null)
     * @param chooseAccount 계정 선택 화면을 꼭 띄운다 (다른 계정으로 로그인, 연결)
     */
    record AccountChoice(String loginHint, boolean chooseAccount) {

        public static final AccountChoice DEFAULT = new AccountChoice(null, false);
        public static final AccountChoice CHOOSE = new AccountChoice(null, true);

        public static AccountChoice remembered(String loginHint) {
            return new AccountChoice(loginHint, false);
        }
    }

    /**
     * 인가 코드를 토큰으로 바꾸고 회원 정보를 읽는다.
     *
     * @throws OAuthClientException 제공자 오류·응답 이상
     */
    SocialProfile fetchProfile(String code, String codeVerifier, String redirectUri);

    /** 제공자 쪽 앱 연결 끊기 (탈퇴·연결 해제). 지원하지 않거나 키가 없으면 아무것도 하지 않는다 */
    default void unlink(String providerUserId) {
    }

    /**
     * @param providerUserId 제공자 회원번호 (카카오 id, 구글 sub)
     * @param verifiedEmail  제공자가 확인한 이메일. 없거나 확인되지 않았으면 null
     * @param nickname       제공자 닉네임 (가입 화면 기본값). 없으면 null
     */
    record SocialProfile(String providerUserId, String verifiedEmail, String nickname) {
    }

    class OAuthClientException extends RuntimeException {
        public OAuthClientException(String message) {
            super(message);
        }

        public OAuthClientException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
