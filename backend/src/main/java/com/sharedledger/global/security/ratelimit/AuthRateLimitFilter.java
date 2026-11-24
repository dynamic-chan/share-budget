package com.sharedledger.global.security.ratelimit;

import java.io.IOException;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.UrlPathHelper;

import com.sharedledger.domain.auth.oauth.entity.OAuthProvider;
import com.sharedledger.global.error.ErrorCode;
import com.sharedledger.global.security.ErrorResponseWriter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * 인증 API 의 IP 별 호출 횟수 제한 (D-29). 한도를 넘으면 구간이 끝날 때까지 429 + Retry-After.
 * 운영에서 리버스 프록시 뒤에 있으면 server.forward-headers-strategy 로 실제 클라이언트 IP 를 쓴다.
 * (서블릿 필터로 중복 등록되지 않도록 빈이 아닌 SecurityConfig 에서 직접 생성한다)
 */
public class AuthRateLimitFilter extends OncePerRequestFilter {

    private record Rule(String name, int limit, Duration window) {
    }

    /**
     * 규칙을 찾을 경로는 스프링이 컨트롤러를 고를 때처럼 퍼센트 인코딩을 풀고 ';' 뒤를 뗀 경로로 본다.
     * 원래 주소(getRequestURI)로 보면 "/api/v1/auth/%6Cogin" 처럼 글자를 인코딩해 제한을 비켜 갈 수 있다.
     */
    private static final UrlPathHelper PATH_HELPER = new UrlPathHelper();

    private final FixedWindowCounter counter;
    private final ErrorResponseWriter errorResponseWriter;
    private final boolean enabled;
    private final Map<String, Rule> rules;

    public AuthRateLimitFilter(FixedWindowCounter counter, ErrorResponseWriter errorResponseWriter, AuthLimitProperties properties) {
        this.counter = counter;
        this.errorResponseWriter = errorResponseWriter;
        AuthLimitProperties.RateLimit limit = properties.rateLimit();
        this.enabled = limit.enabled();
        Map<String, Rule> map = new HashMap<>(Map.of(
                "POST /api/v1/auth/login", new Rule("login", limit.loginPerMinute(), Duration.ofMinutes(1)),
                "POST /api/v1/auth/signup", new Rule("signup", limit.signupPerTenMinutes(), Duration.ofMinutes(10)),
                "GET /api/v1/auth/email-availability", new Rule("email-check", limit.emailCheckPerMinute(), Duration.ofMinutes(1)),
                "POST /api/v1/auth/refresh", new Rule("refresh", limit.refreshPerMinute(), Duration.ofMinutes(1)),
                // 재설정 요청(메일 발송)과 재설정 확인(토큰 대입)은 각각 센다 (D-31)
                "POST /api/v1/auth/password-reset/request", new Rule("reset-request", limit.passwordResetPerTenMinutes(), Duration.ofMinutes(10)),
                "POST /api/v1/auth/password-reset/confirm", new Rule("reset-confirm", limit.passwordResetPerTenMinutes(), Duration.ofMinutes(10)),
                // 이메일 인증 확인(토큰 대입)·다시 보내기(메일 발송)도 같은 한도로 따로 센다 (D-50)
                "POST /api/v1/auth/email-verification/confirm", new Rule("verify-confirm", limit.passwordResetPerTenMinutes(), Duration.ofMinutes(10)),
                "POST /api/v1/auth/email-verification/resend", new Rule("verify-resend", limit.passwordResetPerTenMinutes(), Duration.ofMinutes(10)),
                // 간편 로그인 가입은 이메일 가입과 같은 한도를 따로 센다 (D-37)
                "POST /api/v1/auth/oauth/signup", new Rule("oauth-signup", limit.signupPerTenMinutes(), Duration.ofMinutes(10))));
        // 간편 로그인 시작·콜백: 제공자별 주소를 한 묶음으로 센다
        Rule oauth = new Rule("oauth", limit.oauthPerMinute(), Duration.ofMinutes(1));
        for (OAuthProvider provider : OAuthProvider.values()) {
            map.put("GET /api/v1/auth/oauth/" + provider.pathName() + "/authorize", oauth);
            map.put("GET /api/v1/auth/oauth/" + provider.pathName() + "/callback", oauth);
        }
        this.rules = Map.copyOf(map);
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !enabled || !rules.containsKey(ruleKey(request));
    }

    private static String ruleKey(HttpServletRequest request) {
        return request.getMethod() + " " + PATH_HELPER.getPathWithinApplication(request);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Rule rule = rules.get(ruleKey(request));
        Optional<Duration> blocked = counter.hit("rate:" + rule.name() + ":" + request.getRemoteAddr(),
                rule.limit(), rule.window(), rule.window());
        if (blocked.isPresent()) {
            errorResponseWriter.writeTooManyRequests(response, ErrorCode.TOO_MANY_REQUESTS, blocked.get());
            return;
        }
        chain.doFilter(request, response);
    }
}
