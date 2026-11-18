package com.sharedledger.domain.auth.oauth.controller;

import java.net.URI;
import java.util.List;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.UriComponentsBuilder;

import com.sharedledger.domain.auth.controller.RefreshCookieManager;
import com.sharedledger.domain.auth.dto.AuthResponse;
import com.sharedledger.domain.auth.oauth.client.OAuthClient;
import com.sharedledger.domain.auth.oauth.client.OAuthClient.AccountChoice;
import com.sharedledger.domain.auth.oauth.client.OAuthClientRegistry;
import com.sharedledger.domain.auth.oauth.dto.OAuthDtos.ProviderResponse;
import com.sharedledger.domain.auth.oauth.dto.OAuthDtos.SignupRequest;
import com.sharedledger.domain.auth.oauth.dto.OAuthDtos.SignupTicketResponse;
import com.sharedledger.domain.auth.oauth.entity.OAuthProvider;
import com.sharedledger.domain.auth.oauth.service.OAuthFlowTokens.Mode;
import com.sharedledger.domain.auth.oauth.service.OAuthService;
import com.sharedledger.domain.auth.oauth.service.OAuthService.Failed;
import com.sharedledger.domain.auth.oauth.service.OAuthService.Linked;
import com.sharedledger.domain.auth.oauth.service.OAuthService.LoggedIn;
import com.sharedledger.domain.auth.oauth.service.OAuthService.Outcome;
import com.sharedledger.domain.auth.oauth.service.OAuthService.SignedUp;
import com.sharedledger.domain.auth.oauth.service.OAuthService.SignupRequired;
import com.sharedledger.domain.auth.oauth.service.OAuthService.Start;
import com.sharedledger.domain.auth.service.ClientInfo;
import com.sharedledger.domain.auth.service.SessionIssuer.AuthSession;
import com.sharedledger.global.error.BusinessException;
import com.sharedledger.global.error.ErrorCode;
import com.sharedledger.global.response.ApiResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/**
 * 간편 로그인 (D-37·D-38). authorize·callback 은 브라우저가 페이지로 여는 주소라 JSON 대신 302 로 응답하고,
 * 결과는 앱의 /oauth/result 화면으로 넘긴다. 토큰은 주소에 싣지 않는다 — 로그인은 Refresh 쿠키,
 * 가입 대기는 서명된 가입 티켓 쿠키로만 전달한다.
 */
@Tag(name = "Auth", description = "회원가입·로그인·토큰")
@RestController
@RequestMapping("/api/v1/auth/oauth")
@RequiredArgsConstructor
public class OAuthController {

    private static final String RESULT_PATH = "/oauth/result";

    private final OAuthService oauthService;
    private final OAuthClientRegistry registry;
    private final OAuthCookies cookies;
    private final RefreshCookieManager refreshCookieManager;

    @Operation(summary = "사용할 수 있는 간편 로그인 제공자", security = {})
    @GetMapping("/providers")
    public ApiResponse<List<ProviderResponse>> providers() {
        return ApiResponse.ok(registry.enabled().stream()
                .map(p -> new ProviderResponse(p.pathName(), p.label()))
                .toList());
    }

    @Operation(summary = "간편 로그인 시작",
            description = "제공자 동의 화면으로 302. next = 끝나고 돌아갈 앱 안 경로. "
                    + "이 기기에서 로그인했던 구글 계정이 있으면 그 계정으로 바로 들어간다(login_hint) — account=choose 면 계정 선택 화면",
            security = {})
    @GetMapping("/{provider}/authorize")
    public ResponseEntity<Void> authorize(@PathVariable String provider, @RequestParam(required = false) String next,
                                          @RequestParam(required = false) String account, HttpServletRequest http) {
        OAuthProvider oauthProvider = OAuthProvider.fromPath(provider).orElse(null);
        if (oauthProvider == null) {
            return redirect(result("error", null, ErrorCode.OAUTH_PROVIDER_DISABLED, "/"));
        }
        AccountChoice choice;
        if ("choose".equals(account)) {
            choice = AccountChoice.CHOOSE;
        } else {
            String hint = remembersAccount(oauthProvider) ? cookies.readHint(http, oauthProvider) : null;
            choice = hint == null ? AccountChoice.DEFAULT : AccountChoice.remembered(hint);
        }
        Start start;
        try {
            start = oauthService.begin(oauthProvider, Mode.LOGIN, null, next, choice);
        } catch (BusinessException e) {
            return redirect(result("error", oauthProvider, e.getErrorCode(), "/"));
        }
        return ResponseEntity.status(HttpStatus.FOUND)
                .location(URI.create(start.authorizationUrl()))
                .header(HttpHeaders.SET_COOKIE, cookies.create(OAuthCookies.STATE, start.stateToken()).toString())
                .header(HttpHeaders.SET_COOKIE, cookies.clear(OAuthCookies.SIGNUP).toString())
                .build();
    }

    @Operation(summary = "간편 로그인 콜백 (제공자가 호출)", description = "결과에 따라 /oauth/result?status=success|signup|linked|error 로 302",
            security = {})
    @GetMapping("/{provider}/callback")
    public ResponseEntity<Void> callback(@PathVariable String provider,
                                         @RequestParam(required = false) String code,
                                         @RequestParam(required = false) String state,
                                         @RequestParam(required = false) String error,
                                         HttpServletRequest http) {
        OAuthProvider oauthProvider = OAuthProvider.fromPath(provider).orElse(null);
        var response = ResponseEntity.status(HttpStatus.FOUND)
                .header(HttpHeaders.SET_COOKIE, cookies.clear(OAuthCookies.STATE).toString());
        if (oauthProvider == null) {
            return response.location(result("error", null, ErrorCode.OAUTH_PROVIDER_DISABLED, "/")).build();
        }

        Outcome outcome = oauthService.complete(oauthProvider, code, state, error,
                cookies.read(http, OAuthCookies.STATE), ClientInfo.from(http));
        return switch (outcome) {
            case LoggedIn in -> remember(response, oauthProvider, in.providerUserId())
                    .header(HttpHeaders.SET_COOKIE, refreshCookieManager.create(in.session().refreshToken()).toString())
                    .location(result("success", oauthProvider, null, in.next())).build();
            case SignupRequired s -> response
                    .header(HttpHeaders.SET_COOKIE, cookies.create(OAuthCookies.SIGNUP, s.ticket()).toString())
                    .location(result("signup", oauthProvider, null, s.next())).build();
            case Linked l -> remember(response, oauthProvider, l.providerUserId())
                    .location(result("linked", oauthProvider, null, l.next())).build();
            case Failed f -> response.location(result("error", oauthProvider, f.code(), f.next())).build();
        };
    }

    @Operation(summary = "간편 가입 화면 정보", description = "가입 티켓 쿠키의 제공자·이메일·닉네임 기본값", security = {})
    @GetMapping("/signup")
    public ApiResponse<SignupTicketResponse> signupInfo(HttpServletRequest http) {
        return ApiResponse.ok(oauthService.ticketInfo(cookies.read(http, OAuthCookies.SIGNUP)));
    }

    @Operation(summary = "간편 가입 완료", description = "닉네임 + 약관 동의. 개인 가계부를 만들고 로그인 상태로 응답한다.", security = {})
    @PostMapping("/signup")
    public ResponseEntity<ApiResponse<AuthResponse>> signup(@Valid @RequestBody SignupRequest request, HttpServletRequest http) {
        SignedUp signedUp = oauthService.signup(cookies.read(http, OAuthCookies.SIGNUP), request.nickname(), ClientInfo.from(http));
        AuthSession session = signedUp.session();
        return remember(ResponseEntity.status(HttpStatus.CREATED), signedUp.provider(), signedUp.providerUserId())
                .header(HttpHeaders.SET_COOKIE, refreshCookieManager.create(session.refreshToken()).toString())
                .header(HttpHeaders.SET_COOKIE, cookies.clear(OAuthCookies.SIGNUP).toString())
                .body(ApiResponse.ok(AuthResponse.bearer(session.accessToken(), session.expiresIn(), session.user())));
    }

    private boolean remembersAccount(OAuthProvider provider) {
        return registry.find(provider).map(OAuthClient::remembersAccount).orElse(false);
    }

    /** 다음 로그인 때 이 계정으로 바로 들어가도록 이 기기에 기억 (지원하는 제공자만) */
    private ResponseEntity.BodyBuilder remember(ResponseEntity.BodyBuilder response, OAuthProvider provider, String providerUserId) {
        return remembersAccount(provider) && providerUserId != null
                ? response.header(HttpHeaders.SET_COOKIE, cookies.hint(provider, providerUserId).toString())
                : response;
    }

    private static ResponseEntity<Void> redirect(URI location) {
        return ResponseEntity.status(HttpStatus.FOUND).location(location).build();
    }

    /** 앱 안 결과 화면 (상대 주소 — 서비스 주소 그대로 돌아간다) */
    private static URI result(String status, OAuthProvider provider, ErrorCode code, String next) {
        UriComponentsBuilder builder = UriComponentsBuilder.fromPath(RESULT_PATH).queryParam("status", status);
        if (provider != null) builder.queryParam("provider", provider.pathName());
        if (code != null) builder.queryParam("code", code.name());
        builder.queryParam("next", next);
        return URI.create(builder.encode().build().toUriString());
    }
}
