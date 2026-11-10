package com.sharedledger.domain.auth.service;

import org.springframework.http.HttpHeaders;

import jakarta.servlet.http.HttpServletRequest;

/** 요청 클라이언트 정보 (토큰 발급·감사 로그 기록용). 컬럼 길이에 맞춰 자른다. */
public record ClientInfo(String ipAddress, String userAgent) {

    private static final int MAX_IP = 45;
    private static final int MAX_USER_AGENT = 255;

    public static ClientInfo from(HttpServletRequest request) {
        return new ClientInfo(
                truncate(request.getRemoteAddr(), MAX_IP),
                truncate(request.getHeader(HttpHeaders.USER_AGENT), MAX_USER_AGENT));
    }

    public static ClientInfo unknown() {
        return new ClientInfo(null, null);
    }

    private static String truncate(String value, int max) {
        if (value == null) return null;
        return value.length() <= max ? value : value.substring(0, max);
    }
}
