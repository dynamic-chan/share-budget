package com.sharedledger.domain.user.controller;

import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.sharedledger.domain.auth.controller.RefreshCookieManager;
import com.sharedledger.domain.auth.dto.AuthResponse;
import com.sharedledger.domain.auth.service.ClientInfo;
import com.sharedledger.domain.auth.service.SessionIssuer.AuthSession;
import com.sharedledger.domain.user.dto.UserRequests;
import com.sharedledger.domain.user.dto.UserResponse;
import com.sharedledger.domain.user.dto.UserSettingsResponse;
import com.sharedledger.domain.user.service.UserService;
import com.sharedledger.global.response.ApiResponse;
import com.sharedledger.global.security.AuthUser;
import com.sharedledger.global.security.CurrentUser;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@Tag(name = "Users", description = "내 정보·설정·회원 탈퇴")
@RestController
@RequestMapping("/api/v1/users/me")
@RequiredArgsConstructor
public class UserController {

    private final UserService userService;
    private final RefreshCookieManager cookieManager;

    @Operation(summary = "내 정보")
    @GetMapping
    public ApiResponse<UserResponse> me(@CurrentUser AuthUser me) {
        return ApiResponse.ok(userService.getMe(me.id()));
    }

    @Operation(summary = "프로필 수정")
    @PatchMapping
    public ApiResponse<UserResponse> updateProfile(@CurrentUser AuthUser me,
                                                   @Valid @RequestBody UserRequests.UpdateProfile request) {
        return ApiResponse.ok(userService.updateProfile(me.id(), request));
    }

    @Operation(summary = "비밀번호 변경", description = "모든 기기에서 로그아웃되고 현재 기기에는 새 토큰이 발급된다.")
    @PatchMapping("/password")
    public ResponseEntity<ApiResponse<AuthResponse>> changePassword(@CurrentUser AuthUser me,
                                                                    @Valid @RequestBody UserRequests.ChangePassword request,
                                                                    HttpServletRequest http) {
        AuthSession session = userService.changePassword(me.id(), request, ClientInfo.from(http));
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, cookieManager.create(session.refreshToken()).toString())
                .body(ApiResponse.ok(AuthResponse.bearer(session.accessToken(), session.expiresIn(), session.user())));
    }

    @Operation(summary = "비밀번호 만들기", description = "소셜로만 가입한 계정용. 이미 비밀번호가 있으면 409.")
    @PostMapping("/password")
    public ResponseEntity<ApiResponse<AuthResponse>> createPassword(@CurrentUser AuthUser me,
                                                                    @Valid @RequestBody UserRequests.CreatePassword request,
                                                                    HttpServletRequest http) {
        AuthSession session = userService.createPassword(me.id(), request, ClientInfo.from(http));
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, cookieManager.create(session.refreshToken()).toString())
                .body(ApiResponse.ok(AuthResponse.bearer(session.accessToken(), session.expiresIn(), session.user())));
    }

    @Operation(summary = "회원 탈퇴", description = "비밀번호 재확인(소셜 전용 계정은 생략). 다른 구성원이 있는 공유 가계부의 유일한 관리자면 409.")
    @DeleteMapping
    public ResponseEntity<ApiResponse<Void>> withdraw(@CurrentUser AuthUser me,
                                                      @Valid @RequestBody UserRequests.Withdraw request) {
        userService.withdraw(me.id(), request);
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, cookieManager.clear().toString())
                .body(ApiResponse.ok());
    }

    @Operation(summary = "내 설정")
    @GetMapping("/settings")
    public ApiResponse<UserSettingsResponse> settings(@CurrentUser AuthUser me) {
        return ApiResponse.ok(userService.getSettings(me.id()));
    }

    @Operation(summary = "설정 변경")
    @PatchMapping("/settings")
    public ApiResponse<UserSettingsResponse> updateSettings(@CurrentUser AuthUser me,
                                                            @Valid @RequestBody UserRequests.UpdateSettings request) {
        return ApiResponse.ok(userService.updateSettings(me.id(), request));
    }
}
