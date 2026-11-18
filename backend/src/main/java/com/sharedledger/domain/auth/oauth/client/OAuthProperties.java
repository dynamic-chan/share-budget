package com.sharedledger.domain.auth.oauth.client;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * 간편 로그인 설정 (D-37). 키는 환경변수로만 주입한다. 클라이언트 ID 가 비어 있는 제공자는 꺼진다.
 *
 * @param publicUrl 사용자가 여는 서비스 주소. 제공자 콜백 주소 = publicUrl + /api/v1/auth/oauth/{provider}/callback
 * @param flowTtl   로그인 시작 ~ 콜백, 콜백 ~ 가입 완료까지 허용 시간
 */
@Validated
@ConfigurationProperties(prefix = "app.oauth")
public record OAuthProperties(@NotBlank String publicUrl, @NotNull Duration flowTtl,
                              @Valid @NotNull Kakao kakao, @Valid @NotNull Google google) {

    /**
     * @param clientId     REST API 키
     * @param clientSecret 카카오 로그인 보안 > Client Secret (사용 설정한 경우만)
     * @param adminKey     어드민 키 — 연결 해제·탈퇴 시 카카오 쪽 연결도 끊는다
     */
    public record Kakao(String clientId, String clientSecret, String adminKey) {
    }

    public record Google(String clientId, String clientSecret) {
    }

    public String redirectUri(String providerPath) {
        String base = publicUrl.endsWith("/") ? publicUrl.substring(0, publicUrl.length() - 1) : publicUrl;
        return base + "/api/v1/auth/oauth/" + providerPath + "/callback";
    }

    static boolean present(String value) {
        return value != null && !value.isBlank();
    }
}
