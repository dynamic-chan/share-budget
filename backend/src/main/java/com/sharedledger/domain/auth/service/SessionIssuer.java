package com.sharedledger.domain.auth.service;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.sharedledger.domain.auth.service.RefreshTokenService.IssuedRefreshToken;
import com.sharedledger.domain.user.dto.UserResponse;
import com.sharedledger.domain.user.entity.User;
import com.sharedledger.domain.user.service.UserReader;
import com.sharedledger.global.security.JwtProvider;

import lombok.RequiredArgsConstructor;

/** 로그인 세션(Access Token + Refresh Token) 발급 */
@Component
@RequiredArgsConstructor
public class SessionIssuer {

    private final JwtProvider jwtProvider;
    private final RefreshTokenService refreshTokenService;
    private final UserReader userReader;
    private final EmailVerificationPolicy emailVerificationPolicy;

    public record AuthSession(String accessToken, long expiresIn, UserResponse user, IssuedRefreshToken refreshToken) {
    }

    /** 새 Refresh Token family 로 세션을 시작한다 (로그인·회원가입·비밀번호 변경). */
    @Transactional
    public AuthSession start(User user, ClientInfo client) {
        return withRefreshToken(user, refreshTokenService.issueNewFamily(user.getId(), client));
    }

    /** 회전으로 받은 Refresh Token 에 새 Access Token 을 붙인다. */
    public AuthSession withRefreshToken(User user, IssuedRefreshToken refreshToken) {
        String accessToken = jwtProvider.createAccessToken(user.getId(), user.getRole(),
                emailVerificationPolicy.isSatisfiedBy(user));
        return new AuthSession(accessToken, jwtProvider.accessTtlSeconds(), userReader.toResponse(user), refreshToken);
    }
}
