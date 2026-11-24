package com.sharedledger.global.config;

import java.util.List;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import com.sharedledger.global.security.AuthUser;
import com.sharedledger.global.security.ErrorResponseWriter;
import com.sharedledger.global.security.JwtAuthenticationFilter;
import com.sharedledger.global.security.JwtProvider;
import com.sharedledger.global.security.RestAccessDeniedHandler;
import com.sharedledger.global.security.RestAuthenticationEntryPoint;
import com.sharedledger.global.security.ratelimit.AuthLimitProperties;
import com.sharedledger.global.security.ratelimit.AuthRateLimitFilter;
import com.sharedledger.global.security.ratelimit.FixedWindowCounter;

import lombok.RequiredArgsConstructor;

/**
 * Stateless JWT 인증 기반 보안 설정.
 * 공개 경로 외에는 전부 Access Token 필요. 가계부 단위 권한(구성원·ADMIN)은 서비스 계층에서 검증한다.
 */
@Configuration
@EnableWebSecurity
@EnableMethodSecurity
@RequiredArgsConstructor
public class SecurityConfig {

    /** 인증 없이 호출 가능한 경로. 추가 시 docs/API.md §2 공개 API 목록도 갱신한다. */
    private static final String[] PUBLIC_GET = {
            "/api/v1/system/ping",
            "/api/v1/auth/email-availability",
            // 간편 로그인 (D-37): 제공자 목록, 시작·콜백(브라우저 이동), 가입 화면 정보
            "/api/v1/auth/oauth/providers",
            "/api/v1/auth/oauth/*/authorize",
            "/api/v1/auth/oauth/*/callback",
            "/api/v1/auth/oauth/signup",
            "/actuator/health",
            "/swagger-ui.html",
            "/swagger-ui/**",
            "/v3/api-docs/**"
    };

    /** refresh·logout 은 Access Token 이 만료된 상태에서도 Refresh 쿠키만으로 호출할 수 있어야 한다. */
    private static final String[] PUBLIC_POST = {
            "/api/v1/auth/signup",
            "/api/v1/auth/login",
            "/api/v1/auth/refresh",
            "/api/v1/auth/logout",
            "/api/v1/auth/password-reset/request",
            "/api/v1/auth/password-reset/confirm",
            "/api/v1/auth/email-verification/confirm",
            "/api/v1/auth/oauth/signup"
    };

    /**
     * 이메일 인증 전(D-50)에도 쓸 수 있는 API — 인증 안내 화면에 필요한 것만.
     * 나머지는 모두 EMAIL_VERIFIED 권한이 필요하다(없으면 403 EMAIL_NOT_VERIFIED).
     */
    private static final String[] UNVERIFIED_GET = {"/api/v1/users/me", "/api/v1/users/me/settings"};
    private static final String[] UNVERIFIED_POST = {"/api/v1/auth/email-verification/resend"};
    private static final String[] UNVERIFIED_DELETE = {"/api/v1/users/me"};

    private final RestAuthenticationEntryPoint authenticationEntryPoint;
    private final RestAccessDeniedHandler accessDeniedHandler;
    private final CorsProperties corsProperties;
    private final JwtProvider jwtProvider;
    private final FixedWindowCounter authLimitCounter;
    private final ErrorResponseWriter errorResponseWriter;
    private final AuthLimitProperties authLimitProperties;

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                // Bearer 토큰 인증이므로 CSRF 토큰 불필요. Refresh 쿠키는 SameSite=Strict + Path 제한으로 보호(D-20)
                .csrf(AbstractHttpConfigurer::disable)
                .cors(cors -> cors.configurationSource(corsConfigurationSource()))
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .headers(headers -> headers
                        .frameOptions(frame -> frame.deny())
                        .contentTypeOptions(contentType -> { }))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                        .requestMatchers(HttpMethod.GET, PUBLIC_GET).permitAll()
                        .requestMatchers(HttpMethod.POST, PUBLIC_POST).permitAll()
                        .requestMatchers("/error").permitAll()
                        .requestMatchers(HttpMethod.GET, UNVERIFIED_GET).authenticated()
                        .requestMatchers(HttpMethod.POST, UNVERIFIED_POST).authenticated()
                        .requestMatchers(HttpMethod.DELETE, UNVERIFIED_DELETE).authenticated()
                        .anyRequest().hasAuthority(AuthUser.EMAIL_VERIFIED_AUTHORITY))
                .addFilterBefore(new AuthRateLimitFilter(authLimitCounter, errorResponseWriter, authLimitProperties),
                        UsernamePasswordAuthenticationFilter.class)
                .addFilterBefore(new JwtAuthenticationFilter(jwtProvider), UsernamePasswordAuthenticationFilter.class)
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint(authenticationEntryPoint)
                        .accessDeniedHandler(accessDeniedHandler));

        return http.build();
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOrigins(corsProperties.allowedOrigins());
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of("Authorization", "Content-Type", "X-Requested-With"));
        config.setAllowCredentials(true); // Refresh Token 쿠키 전송
        config.setMaxAge(3600L);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/**", config);
        return source;
    }
}
