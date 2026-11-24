package com.sharedledger.domain.auth.controller;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.sharedledger.domain.auth.dto.AuthResponse;
import com.sharedledger.domain.auth.dto.EmailAvailabilityResponse;
import com.sharedledger.domain.auth.dto.EmailVerificationRequests;
import com.sharedledger.domain.auth.dto.LoginRequest;
import com.sharedledger.domain.auth.dto.PasswordResetRequests;
import com.sharedledger.domain.auth.dto.SignupRequest;
import com.sharedledger.domain.auth.service.AuthService;
import com.sharedledger.domain.auth.service.ClientInfo;
import com.sharedledger.domain.auth.service.EmailVerificationService;
import com.sharedledger.domain.auth.service.PasswordResetService;
import com.sharedledger.domain.auth.service.SessionIssuer.AuthSession;
import com.sharedledger.global.error.BusinessException;
import com.sharedledger.global.error.ErrorCode;
import com.sharedledger.global.error.ErrorResponse;
import com.sharedledger.global.response.ApiResponse;
import com.sharedledger.global.security.AuthUser;
import com.sharedledger.global.security.CurrentUser;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import lombok.RequiredArgsConstructor;

@Tag(name = "Auth", description = "회원가입·로그인·토큰")
@Validated
@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;
    private final RefreshCookieManager cookieManager;
    private final PasswordResetService passwordResetService;
    private final EmailVerificationService emailVerificationService;

    @Operation(summary = "회원가입", description = "개인 가계부를 자동 생성하고 바로 로그인 상태로 응답한다.", security = {})
    @PostMapping("/signup")
    public ResponseEntity<ApiResponse<AuthResponse>> signup(@Valid @RequestBody SignupRequest request,
                                                            HttpServletRequest http) {
        return withSession(HttpStatus.CREATED, authService.signup(request, ClientInfo.from(http)));
    }

    @Operation(summary = "이메일 사용 가능 여부", security = {})
    @GetMapping("/email-availability")
    public ApiResponse<EmailAvailabilityResponse> emailAvailability(
            @RequestParam @NotBlank(message = "이메일을 입력해 주세요.") @Email(message = "이메일 형식이 올바르지 않습니다.") String email) {
        return ApiResponse.ok(authService.checkEmail(email));
    }

    @Operation(summary = "로그인", security = {})
    @PostMapping("/login")
    public ResponseEntity<ApiResponse<AuthResponse>> login(@Valid @RequestBody LoginRequest request,
                                                           HttpServletRequest http) {
        return withSession(HttpStatus.OK, authService.login(request, ClientInfo.from(http)));
    }

    @Operation(summary = "토큰 재발급", description = "Refresh 쿠키로 새 Access Token 과 새 Refresh 쿠키를 발급한다(회전).", security = {})
    @PostMapping("/refresh")
    public ResponseEntity<ApiResponse<AuthResponse>> refresh(HttpServletRequest http) {
        try {
            return withSession(HttpStatus.OK, authService.refresh(cookieManager.read(http), ClientInfo.from(http)));
        } catch (BusinessException e) {
            var response = ResponseEntity.status(e.getErrorCode().getStatus());
            // 무효한 쿠키는 지워서 브라우저가 계속 보내지 않게 한다.
            // 단, 다른 탭이 방금 회전시킨 경우(ROTATED)는 브라우저의 새 쿠키를 지우면 안 된다.
            if (e.getErrorCode() != ErrorCode.REFRESH_TOKEN_ROTATED) {
                response.header(HttpHeaders.SET_COOKIE, cookieManager.clear().toString());
            }
            return response.body(ApiResponse.fail(ErrorResponse.of(e.getErrorCode(), e.getMessage())));
        }
    }

    @Operation(summary = "로그아웃", description = "현재 기기의 Refresh Token 을 폐기하고 쿠키를 삭제한다.", security = {})
    @PostMapping("/logout")
    public ResponseEntity<ApiResponse<Void>> logout(HttpServletRequest http) {
        authService.logout(cookieManager.read(http));
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, cookieManager.clear().toString())
                .body(ApiResponse.ok());
    }

    @Operation(summary = "비밀번호 재설정 메일 요청",
            description = "가입된 이메일이면 30분 동안 한 번 쓸 수 있는 재설정 링크를 보낸다. 가입 여부와 관계없이 같은 응답(200).",
            security = {})
    @PostMapping("/password-reset/request")
    public ApiResponse<Void> requestPasswordReset(@Valid @RequestBody PasswordResetRequests.Request request,
                                                  HttpServletRequest http) {
        passwordResetService.request(request.email(), ClientInfo.from(http));
        return ApiResponse.ok();
    }

    @Operation(summary = "비밀번호 재설정",
            description = "메일 링크의 토큰으로 새 비밀번호를 정한다. 성공하면 모든 기기에서 로그아웃되므로 다시 로그인한다.",
            security = {})
    @PostMapping("/password-reset/confirm")
    public ResponseEntity<ApiResponse<Void>> confirmPasswordReset(@Valid @RequestBody PasswordResetRequests.Confirm request,
                                                                  HttpServletRequest http) {
        passwordResetService.confirm(request.token(), request.newPassword(), ClientInfo.from(http));
        // 이 브라우저에 남은 Refresh 쿠키도 지운다 (서버에서는 이미 모두 폐기됨)
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, cookieManager.clear().toString())
                .body(ApiResponse.ok());
    }

    @Operation(summary = "이메일 인증",
            description = "인증 메일 링크의 토큰으로 이메일 인증을 마친다(24시간 1회용). 로그인하지 않은 브라우저에서도 호출할 수 있다. "
                    + "로그인한 화면은 이어서 토큰 재발급(refresh)으로 인증된 Access Token 을 받는다.",
            security = {})
    @PostMapping("/email-verification/confirm")
    public ApiResponse<Void> confirmEmailVerification(@Valid @RequestBody EmailVerificationRequests.Confirm request) {
        emailVerificationService.confirm(request.token());
        return ApiResponse.ok();
    }

    @Operation(summary = "인증 메일 다시 보내기",
            description = "인증 전 계정으로 인증 메일을 다시 보낸다. 60초 간격·시간당 5회를 넘으면 429(Retry-After). 이미 인증했으면 아무것도 하지 않는다.")
    @PostMapping("/email-verification/resend")
    public ApiResponse<Void> resendEmailVerification(@CurrentUser AuthUser me, HttpServletRequest http) {
        emailVerificationService.resend(me.id(), ClientInfo.from(http));
        return ApiResponse.ok();
    }

    private ResponseEntity<ApiResponse<AuthResponse>> withSession(HttpStatus status, AuthSession session) {
        return ResponseEntity.status(status)
                .header(HttpHeaders.SET_COOKIE, cookieManager.create(session.refreshToken()).toString())
                .body(ApiResponse.ok(AuthResponse.bearer(session.accessToken(), session.expiresIn(), session.user())));
    }
}
