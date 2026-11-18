package com.sharedledger.domain.auth.oauth.controller;

import java.time.Duration;
import java.util.regex.Pattern;

import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;
import org.springframework.web.util.WebUtils;

import com.sharedledger.domain.auth.oauth.client.OAuthProperties;
import com.sharedledger.domain.auth.oauth.entity.OAuthProvider;
import com.sharedledger.global.security.RefreshCookieProperties;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;

/**
 * 간편 로그인 흐름 쿠키 (서명된 값, HttpOnly).
 * 제공자 화면에서 돌아오는 콜백은 다른 사이트에서 시작된 이동이라 SameSite=Strict 쿠키가 실리지 않는다 → Lax.
 * Path 를 /api/v1/auth/oauth 로 좁혀 다른 API 에는 보내지 않는다.
 */
@Component
@RequiredArgsConstructor
public class OAuthCookies {

    public static final String STATE = "sl_oauth_state";
    public static final String SIGNUP = "sl_oauth_signup";
    private static final String PATH = "/api/v1/auth/oauth";
    /** 이 기기에서 마지막으로 로그인한 제공자 계정 (login_hint). 회원번호만 담고, 로그인 상태와는 무관하다 */
    private static final String HINT_PREFIX = "sl_oauth_hint_";
    private static final Duration HINT_TTL = Duration.ofDays(180);
    /** 구글 sub 는 숫자 21자 안팎. 쿠키는 사용자가 바꿀 수 있으므로 형식이 다르면 무시한다 */
    private static final Pattern HINT_FORMAT = Pattern.compile("[0-9A-Za-z._-]{1,128}");

    private final RefreshCookieProperties refreshCookie;
    private final OAuthProperties properties;

    public static String hintName(OAuthProvider provider) {
        return HINT_PREFIX + provider.pathName();
    }

    public ResponseCookie hint(OAuthProvider provider, String providerUserId) {
        return ResponseCookie.from(hintName(provider), providerUserId)
                .httpOnly(true)
                .secure(refreshCookie.secure())
                .sameSite("Lax")
                .path(PATH)
                .maxAge(HINT_TTL)
                .build();
    }

    public String readHint(HttpServletRequest request, OAuthProvider provider) {
        String value = read(request, hintName(provider));
        return value != null && HINT_FORMAT.matcher(value).matches() ? value : null;
    }

    public ResponseCookie create(String name, String value) {
        return ResponseCookie.from(name, value)
                .httpOnly(true)
                .secure(refreshCookie.secure())
                .sameSite("Lax")
                .path(PATH)
                .maxAge(properties.flowTtl())
                .build();
    }

    public ResponseCookie clear(String name) {
        return ResponseCookie.from(name, "")
                .httpOnly(true)
                .secure(refreshCookie.secure())
                .sameSite("Lax")
                .path(PATH)
                .maxAge(0)
                .build();
    }

    public String read(HttpServletRequest request, String name) {
        Cookie cookie = WebUtils.getCookie(request, name);
        return cookie == null ? null : cookie.getValue();
    }
}
