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
    String authorizationUrl(String state, String codeChallenge, String redirectUri);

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
