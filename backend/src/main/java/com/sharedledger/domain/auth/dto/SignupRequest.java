package com.sharedledger.domain.auth.dto;

import com.sharedledger.domain.user.dto.PasswordPolicy;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record SignupRequest(
        @NotBlank(message = "이메일을 입력해 주세요.")
        @Email(message = "이메일 형식이 올바르지 않습니다.")
        @Size(max = 255, message = "이메일이 너무 깁니다.")
        String email,

        @NotBlank(message = "비밀번호를 입력해 주세요.")
        @Size(min = PasswordPolicy.MIN_LENGTH, max = PasswordPolicy.MAX_LENGTH, message = PasswordPolicy.LENGTH_MESSAGE)
        @Pattern(regexp = PasswordPolicy.PATTERN, message = PasswordPolicy.PATTERN_MESSAGE)
        String password,

        @NotBlank(message = "닉네임을 입력해 주세요.")
        @Size(max = 30, message = "닉네임은 30자 이하로 입력해 주세요.")
        String nickname,

        /** 이용약관·개인정보 수집·이용 동의 (필수, D-32). 값이 없으면 false 로 보고 거절한다 */
        @AssertTrue(message = "이용약관과 개인정보 수집·이용에 동의해 주세요.")
        boolean agreedToTerms,

        /** 만 14세 이상 확인 (필수, D-51). 만 14세 미만은 가입할 수 없다 */
        @AssertTrue(message = "만 14세 이상만 가입할 수 있어요.")
        boolean atLeast14
) {
}
