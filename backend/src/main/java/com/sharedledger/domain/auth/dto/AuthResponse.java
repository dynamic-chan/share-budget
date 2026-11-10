package com.sharedledger.domain.auth.dto;

import com.sharedledger.domain.user.dto.UserResponse;

/** 로그인·회원가입·토큰 재발급 응답. Refresh Token 은 본문이 아닌 HttpOnly 쿠키로 전달한다. */
public record AuthResponse(String accessToken, String tokenType, long expiresIn, UserResponse user) {

    public static AuthResponse bearer(String accessToken, long expiresIn, UserResponse user) {
        return new AuthResponse(accessToken, "Bearer", expiresIn, user);
    }
}
