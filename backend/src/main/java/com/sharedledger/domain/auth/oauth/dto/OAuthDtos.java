package com.sharedledger.domain.auth.oauth.dto;

import java.time.Instant;
import java.util.List;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** 간편 로그인 요청·응답 DTO 모음 */
public final class OAuthDtos {

    private OAuthDtos() {
    }

    /** 로그인 화면에 보여 줄 제공자 (키가 설정된 것만) */
    public record ProviderResponse(String provider, String label) {
    }

    /**
     * 가입 화면 정보. 제공자 회원번호는 내려보내지 않는다.
     *
     * @param email 제공자가 확인한 이메일 (없으면 null — 이메일 없이 가입, D-38)
     */
    public record SignupTicketResponse(String provider, String label, String email, String nickname, String next) {
    }

    public record SignupRequest(
            @NotBlank(message = "닉네임을 입력해 주세요.")
            @Size(max = 30, message = "닉네임은 30자 이하로 입력해 주세요.")
            String nickname,

            @NotNull(message = "이용약관과 개인정보 수집·이용에 동의해 주세요.")
            @AssertTrue(message = "이용약관과 개인정보 수집·이용에 동의해 주세요.")
            Boolean agreedToTerms,

            /** 만 14세 이상 확인 (필수, D-51) */
            @NotNull(message = "만 14세 이상만 가입할 수 있어요.")
            @AssertTrue(message = "만 14세 이상만 가입할 수 있어요.")
            Boolean atLeast14
    ) {
    }

    /** 설정 > 로그인 수단 */
    public record LoginMethodsResponse(boolean hasPassword, String email, List<SocialAccountResponse> providers) {
    }

    /**
     * @param enabled 지금 연결할 수 있는 제공자인지 (키 설정 여부)
     * @param email   연결 당시 제공자가 확인한 이메일
     */
    public record SocialAccountResponse(String provider, String label, boolean enabled, boolean linked,
                                        String email, Instant linkedAt) {
    }

    public record LinkStartRequest(@Size(max = 200) String next) {
    }

    public record LinkStartResponse(String authorizationUrl) {
    }
}
