package com.sharedledger.domain.auth.oauth.client;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.util.UriComponentsBuilder;

import com.fasterxml.jackson.databind.JsonNode;
import com.sharedledger.domain.auth.oauth.entity.OAuthProvider;

/**
 * 카카오 로그인 (REST API). 이메일은 카카오가 유효·인증됐다고 알려 준 경우에만 쓴다.
 * 동의 항목(닉네임·이메일)은 카카오 디벨로퍼스 콘솔에서 설정한다 — docs/DEPLOYMENT.md
 */
@Component
public class KakaoOAuthClient implements OAuthClient {

    private static final String AUTHORIZE_URL = "https://kauth.kakao.com/oauth/authorize";
    private static final String TOKEN_URL = "https://kauth.kakao.com/oauth/token";
    private static final String USER_URL = "https://kapi.kakao.com/v2/user/me";
    private static final String UNLINK_URL = "https://kapi.kakao.com/v1/user/unlink";

    private final OAuthProperties.Kakao properties;
    private final RestClient rest;

    public KakaoOAuthClient(OAuthProperties properties, OAuthHttp http) {
        this.properties = properties.kakao();
        this.rest = http.client();
    }

    @Override
    public OAuthProvider provider() {
        return OAuthProvider.KAKAO;
    }

    @Override
    public boolean isConfigured() {
        return OAuthProperties.present(properties.clientId());
    }

    @Override
    public String authorizationUrl(String state, String codeChallenge, String redirectUri, AccountChoice choice) {
        // 카카오는 카카오 계정에 로그인된 브라우저라면 동의 후 바로 돌아오므로 계정 지정을 하지 않는다
        return UriComponentsBuilder.fromUriString(AUTHORIZE_URL)
                .queryParam("response_type", "code")
                .queryParam("client_id", properties.clientId())
                .queryParam("redirect_uri", redirectUri)
                .queryParam("state", state)
                .queryParam("code_challenge", codeChallenge)
                .queryParam("code_challenge_method", "S256")
                .encode()
                .toUriString();
    }

    @Override
    public SocialProfile fetchProfile(String code, String codeVerifier, String redirectUri) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "authorization_code");
        form.add("client_id", properties.clientId());
        form.add("redirect_uri", redirectUri);
        form.add("code", code);
        form.add("code_verifier", codeVerifier);
        if (OAuthProperties.present(properties.clientSecret())) {
            form.add("client_secret", properties.clientSecret());
        }
        try {
            JsonNode token = rest.post().uri(TOKEN_URL)
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(form)
                    .retrieve()
                    .body(JsonNode.class);
            String accessToken = OAuthHttp.text(token, "access_token");
            if (accessToken == null) throw new OAuthClientException("카카오 토큰 응답에 access_token 이 없습니다.");

            JsonNode me = rest.get().uri(USER_URL)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                    .retrieve()
                    .body(JsonNode.class);
            String id = OAuthHttp.text(me, "id");
            if (id == null) throw new OAuthClientException("카카오 회원번호가 없습니다.");

            JsonNode account = me.path("kakao_account");
            boolean emailUsable = account.path("is_email_valid").asBoolean(false) && account.path("is_email_verified").asBoolean(false);
            String email = emailUsable ? OAuthHttp.text(account, "email") : null;
            String nickname = OAuthHttp.text(account.path("profile"), "nickname");
            if (nickname == null) nickname = OAuthHttp.text(me.path("properties"), "nickname");
            return new SocialProfile(id, email, nickname);
        } catch (RestClientException e) {
            throw new OAuthClientException("카카오 로그인 처리 실패", e);
        }
    }

    @Override
    public void unlink(String providerUserId) {
        if (!OAuthProperties.present(properties.adminKey())) return;
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("target_id_type", "user_id");
        form.add("target_id", providerUserId);
        try {
            rest.post().uri(UNLINK_URL)
                    .header(HttpHeaders.AUTHORIZATION, "KakaoAK " + properties.adminKey())
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(form)
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientException e) {
            throw new OAuthClientException("카카오 연결 끊기 실패", e);
        }
    }
}
