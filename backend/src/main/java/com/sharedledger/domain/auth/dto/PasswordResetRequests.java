package com.sharedledger.domain.auth.dto;

import com.sharedledger.domain.user.dto.PasswordPolicy;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** 비밀번호 재설정 요청 본문 (D-31) */
public final class PasswordResetRequests {

    private PasswordResetRequests() {
    }

    public record Request(
            @NotBlank(message = "이메일을 입력해 주세요.")
            @Email(message = "이메일 형식이 올바르지 않습니다.")
            @Size(max = 255, message = "이메일이 너무 깁니다.")
            String email
    ) {
    }

    public record Confirm(
            @NotBlank(message = "재설정 링크가 올바르지 않습니다.")
            @Size(max = 100, message = "재설정 링크가 올바르지 않습니다.")
            String token,

            @NotBlank(message = "새 비밀번호를 입력해 주세요.")
            @Size(min = PasswordPolicy.MIN_LENGTH, max = PasswordPolicy.MAX_LENGTH, message = PasswordPolicy.LENGTH_MESSAGE)
            @Pattern(regexp = PasswordPolicy.PATTERN, message = PasswordPolicy.PATTERN_MESSAGE)
            String newPassword
    ) {
    }
}
