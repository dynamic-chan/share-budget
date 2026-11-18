package com.sharedledger.domain.user.dto;

import com.sharedledger.domain.user.entity.Theme;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** 내 정보 관련 요청 DTO 모음 */
public final class UserRequests {

    private UserRequests() {
    }

    public record UpdateProfile(
            @NotBlank(message = "닉네임을 입력해 주세요.")
            @Size(max = 30, message = "닉네임은 30자 이하로 입력해 주세요.")
            String nickname
    ) {
    }

    public record ChangePassword(
            @NotBlank(message = "현재 비밀번호를 입력해 주세요.")
            @Size(max = PasswordPolicy.MAX_LENGTH)
            String currentPassword,

            @NotBlank(message = "새 비밀번호를 입력해 주세요.")
            @Size(min = PasswordPolicy.MIN_LENGTH, max = PasswordPolicy.MAX_LENGTH, message = PasswordPolicy.LENGTH_MESSAGE)
            @Pattern(regexp = PasswordPolicy.PATTERN, message = PasswordPolicy.PATTERN_MESSAGE)
            String newPassword
    ) {
    }

    /** 소셜로만 가입한 계정의 비밀번호 만들기 */
    public record CreatePassword(
            @NotBlank(message = "새 비밀번호를 입력해 주세요.")
            @Size(min = PasswordPolicy.MIN_LENGTH, max = PasswordPolicy.MAX_LENGTH, message = PasswordPolicy.LENGTH_MESSAGE)
            @Pattern(regexp = PasswordPolicy.PATTERN, message = PasswordPolicy.PATTERN_MESSAGE)
            String newPassword
    ) {
    }

    /** password: 비밀번호가 있는 계정은 필수(서비스에서 확인), 소셜 전용 계정은 비워 둔다 */
    public record Withdraw(
            @Size(max = PasswordPolicy.MAX_LENGTH)
            String password
    ) {
    }

    /** 기본 가계부 변경은 가계부 권한 검증이 필요하므로 STEP 4 에서 추가한다. */
    public record UpdateSettings(
            @NotNull @Min(0) @Max(6) Integer weekStartDay,
            @NotNull Theme theme,
            @NotNull Boolean notifyNewTransaction,
            @NotNull Boolean notifyBudgetExceeded,
            @NotNull Boolean notifySettlement
    ) {
    }
}
