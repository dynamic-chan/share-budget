package com.sharedledger.domain.auth.oauth.controller;

import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.sharedledger.domain.auth.oauth.client.OAuthClient.AccountChoice;
import com.sharedledger.domain.auth.oauth.dto.OAuthDtos.LinkStartRequest;
import com.sharedledger.domain.auth.oauth.dto.OAuthDtos.LinkStartResponse;
import com.sharedledger.domain.auth.oauth.dto.OAuthDtos.LoginMethodsResponse;
import com.sharedledger.domain.auth.oauth.entity.OAuthProvider;
import com.sharedledger.domain.auth.oauth.service.OAuthFlowTokens.Mode;
import com.sharedledger.domain.auth.oauth.service.OAuthService;
import com.sharedledger.domain.auth.oauth.service.OAuthService.Start;
import com.sharedledger.domain.auth.oauth.service.SocialAccountService;
import com.sharedledger.domain.user.service.UserReader;
import com.sharedledger.global.error.BusinessException;
import com.sharedledger.global.error.ErrorCode;
import com.sharedledger.global.response.ApiResponse;
import com.sharedledger.global.security.AuthUser;
import com.sharedledger.global.security.CurrentUser;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/** 설정 > 로그인 수단 (D-37) */
@Tag(name = "Users", description = "내 정보·설정·회원 탈퇴")
@RestController
@RequestMapping("/api/v1/users/me/social-accounts")
@RequiredArgsConstructor
public class SocialAccountController {

    private final SocialAccountService socialAccountService;
    private final OAuthService oauthService;
    private final OAuthCookies cookies;
    private final UserReader userReader;

    @Operation(summary = "로그인 수단", description = "비밀번호 유무와 제공자별 연결 상태")
    @GetMapping
    public ApiResponse<LoginMethodsResponse> list(@CurrentUser AuthUser me) {
        return ApiResponse.ok(socialAccountService.loginMethods(me.id()));
    }

    @Operation(summary = "소셜 계정 연결 시작",
            description = "흐름 쿠키를 심고 제공자 동의 화면 주소를 돌려준다. 프론트는 그 주소로 이동하고, 끝나면 /oauth/result?status=linked 로 돌아온다.")
    @PostMapping("/{provider}/link")
    public ResponseEntity<ApiResponse<LinkStartResponse>> startLink(@CurrentUser AuthUser me, @PathVariable String provider,
                                                                    @Valid @RequestBody(required = false) LinkStartRequest request) {
        userReader.getActiveUser(me.id());
        OAuthProvider oauthProvider = OAuthProvider.fromPath(provider)
                .orElseThrow(() -> new BusinessException(ErrorCode.OAUTH_PROVIDER_DISABLED));
        Start start = oauthService.begin(oauthProvider, Mode.LINK, me.id(), request == null ? null : request.next(),
                AccountChoice.CHOOSE);
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, cookies.create(OAuthCookies.STATE, start.stateToken()).toString())
                .body(ApiResponse.ok(new LinkStartResponse(start.authorizationUrl())));
    }

    @Operation(summary = "소셜 계정 연결 해제", description = "비밀번호가 없는 계정의 마지막 로그인 수단이면 409")
    @DeleteMapping("/{provider}")
    public ApiResponse<Void> unlink(@CurrentUser AuthUser me, @PathVariable String provider) {
        OAuthProvider oauthProvider = OAuthProvider.fromPath(provider)
                .orElseThrow(() -> new BusinessException(ErrorCode.SOCIAL_ACCOUNT_NOT_FOUND));
        socialAccountService.unlink(me.id(), oauthProvider);
        return ApiResponse.ok();
    }
}
