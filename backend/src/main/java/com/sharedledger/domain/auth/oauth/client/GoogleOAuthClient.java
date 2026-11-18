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
 * 구글 로그인 (OpenID Connect, 인가 코드 + PKCE). 회원 정보는 토큰 엔드포인트에서 TLS 로 직접 받은
 * 액세스 토큰으로 userinfo 를 읽는다. 이메일은 email_verified 인 경우에만 쓴다.
 * 구글 쪽 연결 끊기는 제공자 토큰을 저장하지 않으므로 하지 않는다(사용자가 구글 계정 설정에서 해제).
 */
@Component
public class GoogleOAuthClient implements OAuthClient {

    private static final String AUTHORIZE_URL = "https://accounts.google.com/o/oauth2/v2/auth";
    private static final String TOKEN_URL = "https://oauth2.googleapis.com/token";
    private static final String USERINFO_URL = "https://openidconnect.googleapis.com/v1/userinfo";

    private final OAuthProperties.Google properties;
    private final RestClient rest;

    public GoogleOAuthClient(OAuthProperties properties, OAuthHttp http) {
        this.properties = properties.google();
        this.rest = http.client();
    }

    @Override
    public OAuthProvider provider() {
        return OAuthProvider.GOOGLE;
    }

    @Override
    public boolean isConfigured() {
        return OAuthProperties.present(properties.clientId()) && OAuthProperties.present(properties.clientSecret());
    }

    @Override
    public boolean remembersAccount() {
        return true;
    }

    /**
     * 계정 선택: 기억한 계정이 있으면 login_hint 로 그 계정에 바로 들어가고(이미 동의했으면 화면 없이 돌아온다),
     * 다른 계정으로·연결할 때는 계정 선택 화면을 띄운다. 둘 다 아니면 구글 기본 동작(계정이 하나면 바로, 여럿이면 선택).
     */
    @Override
    public String authorizationUrl(String state, String codeChallenge, String redirectUri, AccountChoice choice) {
        UriComponentsBuilder builder = UriComponentsBuilder.fromUriString(AUTHORIZE_URL)
                .queryParam("response_type", "code")
                .queryParam("client_id", properties.clientId())
                .queryParam("redirect_uri", redirectUri)
                .queryParam("scope", "openid email profile")
                .queryParam("state", state)
                .queryParam("code_challenge", codeChallenge)
                .queryParam("code_challenge_method", "S256");
        if (choice.chooseAccount()) {
            builder.queryParam("prompt", "select_account");
        } else if (choice.loginHint() != null) {
            builder.queryParam("login_hint", choice.loginHint());
        }
        return builder.encode().toUriString();
    }

    @Override
    public SocialProfile fetchProfile(String code, String codeVerifier, String redirectUri) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "authorization_code");
        form.add("client_id", properties.clientId());
        form.add("client_secret", properties.clientSecret());
        form.add("redirect_uri", redirectUri);
        form.add("code", code);
        form.add("code_verifier", codeVerifier);
        try {
            JsonNode token = rest.post().uri(TOKEN_URL)
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(form)
                    .retrieve()
                    .body(JsonNode.class);
            String accessToken = OAuthHttp.text(token, "access_token");
            if (accessToken == null) throw new OAuthClientException("구글 토큰 응답에 access_token 이 없습니다.");

            JsonNode info = rest.get().uri(USERINFO_URL)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                    .retrieve()
                    .body(JsonNode.class);
            String sub = OAuthHttp.text(info, "sub");
            if (sub == null) throw new OAuthClientException("구글 회원번호(sub)가 없습니다.");
            String email = info.path("email_verified").asBoolean(false) ? OAuthHttp.text(info, "email") : null;
            return new SocialProfile(sub, email, OAuthHttp.text(info, "name"));
        } catch (RestClientException e) {
            throw new OAuthClientException("구글 로그인 처리 실패", e);
        }
    }
}
