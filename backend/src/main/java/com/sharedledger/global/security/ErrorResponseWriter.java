package com.sharedledger.global.security;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sharedledger.global.error.ErrorCode;
import com.sharedledger.global.error.ErrorResponse;
import com.sharedledger.global.error.TooManyRequestsException;
import com.sharedledger.global.response.ApiResponse;

import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;

/**
 * Security 필터 단계(컨트롤러 진입 전)에서 발생한 오류를 공통 응답 형식으로 기록한다.
 */
@Component
@RequiredArgsConstructor
public class ErrorResponseWriter {

    private final ObjectMapper objectMapper;

    public void write(HttpServletResponse response, ErrorCode errorCode) throws IOException {
        write(response, errorCode, ErrorResponse.of(errorCode));
    }

    /** 429 + Retry-After 헤더 */
    public void writeTooManyRequests(HttpServletResponse response, ErrorCode errorCode, Duration retryAfter) throws IOException {
        TooManyRequestsException e = new TooManyRequestsException(errorCode, retryAfter);
        response.setHeader(HttpHeaders.RETRY_AFTER, String.valueOf(e.getRetryAfterSeconds()));
        write(response, errorCode, ErrorResponse.of(errorCode, e.getMessage()));
    }

    private void write(HttpServletResponse response, ErrorCode errorCode, ErrorResponse body) throws IOException {
        response.setStatus(errorCode.getStatus().value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        objectMapper.writeValue(response.getWriter(), ApiResponse.fail(body));
    }
}
