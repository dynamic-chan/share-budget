package com.sharedledger.global.security;

import java.io.IOException;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;

import com.sharedledger.global.error.ErrorCode;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;

/** 인증은 되었으나 권한이 없는 요청 → 403 + 공통 응답 형식 */
@Component
@RequiredArgsConstructor
public class RestAccessDeniedHandler implements AccessDeniedHandler {

    private final ErrorResponseWriter errorResponseWriter;

    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response,
                       AccessDeniedException accessDeniedException) throws IOException {
        // 로그인은 했지만 이메일 인증 전이면 화면이 인증 안내로 바꿀 수 있게 따로 알린다 (D-50)
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        boolean unverified = authentication != null
                && authentication.getPrincipal() instanceof AuthUser user
                && !user.emailVerified();
        errorResponseWriter.write(response, unverified ? ErrorCode.EMAIL_NOT_VERIFIED : ErrorCode.FORBIDDEN);
    }
}
