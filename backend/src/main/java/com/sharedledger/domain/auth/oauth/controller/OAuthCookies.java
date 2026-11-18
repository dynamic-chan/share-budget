package com.sharedledger.domain.auth.oauth.controller;

import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;
import org.springframework.web.util.WebUtils;

import com.sharedledger.domain.auth.oauth.client.OAuthProperties;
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

    private final RefreshCookieProperties refreshCookie;
    private final OAuthProperties properties;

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
