package com.sharedledger.domain.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 가입 이메일 인증 요청 본문 (D-50) */
public final class EmailVerificationRequests {

    private EmailVerificationRequests() {
    }

    public record Confirm(
            @NotBlank(message = "인증 링크가 올바르지 않습니다.")
            @Size(max = 100, message = "인증 링크가 올바르지 않습니다.")
            String token
    ) {
    }
}
