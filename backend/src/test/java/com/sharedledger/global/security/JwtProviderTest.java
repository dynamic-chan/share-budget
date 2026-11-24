package com.sharedledger.global.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.Date;

import org.junit.jupiter.api.Test;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;

import com.sharedledger.domain.user.entity.UserRole;
import com.sharedledger.support.MutableClock;

/** Access Token 발급·검증 단위 테스트 (Spring 없이) */
class JwtProviderTest {

    private static final String SECRET = base64("unit-test-secret-key-must-be-at-least-32-bytes!!");
    private static final String OTHER_SECRET = base64("another-secret-key-also-at-least-32-bytes-long!!");

    private final MutableClock clock = new MutableClock();
    private final JwtProvider provider = new JwtProvider(properties(SECRET, "shared-ledger"), clock);

    @Test
    void 발급한_토큰을_검증하면_사용자_id와_역할을_돌려준다() {
        String token = provider.createAccessToken(42L, UserRole.USER, true);

        assertThat(provider.parse(token)).contains(new AuthUser(42L, UserRole.USER, true));
        assertThat(provider.accessTtlSeconds()).isEqualTo(1800);
    }

    @Test
    void 이메일_인증_전이면_토큰에_남긴다() {
        String token = provider.createAccessToken(7L, UserRole.USER, false);

        assertThat(provider.parse(token)).contains(new AuthUser(7L, UserRole.USER, false));
    }

    @Test
    void 인증_여부가_없는_예전_토큰은_인증된_것으로_본다() {
        String legacy = Jwts.builder()
                .issuer("shared-ledger")
                .subject("8")
                .claim("role", "USER")
                .issuedAt(Date.from(clock.instant()))
                .expiration(Date.from(clock.instant().plus(Duration.ofMinutes(5))))
                .signWith(Keys.hmacShaKeyFor(Decoders.BASE64.decode(SECRET)))
                .compact();

        assertThat(provider.parse(legacy)).contains(new AuthUser(8L, UserRole.USER, true));
    }

    @Test
    void 만료된_토큰은_거부한다() {
        String token = provider.createAccessToken(1L, UserRole.USER, true);

        clock.advance(Duration.ofMinutes(31));

        assertThat(provider.parse(token)).isEmpty();
    }

    @Test
    void 페이로드를_바꾼_토큰은_서명_검증에_실패한다() {
        String[] parts = provider.createAccessToken(1L, UserRole.USER, true).split("\\.");
        String forgedPayload = Base64.getUrlEncoder().withoutPadding().encodeToString(
                "{\"iss\":\"shared-ledger\",\"sub\":\"999\",\"role\":\"SYSTEM_ADMIN\",\"exp\":4102444800}"
                        .getBytes(StandardCharsets.UTF_8));

        assertThat(provider.parse(parts[0] + "." + forgedPayload + "." + parts[2])).isEmpty();
    }

    @Test
    void 다른_키로_서명한_토큰은_거부한다() {
        String foreign = new JwtProvider(properties(OTHER_SECRET, "shared-ledger"), clock)
                .createAccessToken(1L, UserRole.USER, true);

        assertThat(provider.parse(foreign)).isEmpty();
    }

    @Test
    void 발급자가_다르면_거부한다() {
        String foreign = new JwtProvider(properties(SECRET, "someone-else"), clock).createAccessToken(1L, UserRole.USER, true);

        assertThat(provider.parse(foreign)).isEmpty();
    }

    @Test
    void 형식이_잘못된_토큰은_예외없이_거부한다() {
        assertThat(provider.parse("not-a-jwt")).isEmpty();
        assertThat(provider.parse("")).isEmpty();
    }

    @Test
    void secret이_256bit_미만이거나_Base64가_아니면_기동에_실패한다() {
        assertThatThrownBy(() -> new JwtProvider(properties(base64("too-short"), "shared-ledger"), clock))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("256bit");
        assertThatThrownBy(() -> new JwtProvider(properties("***not base64***", "shared-ledger"), clock))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void 환경변수가_없으면_설정되지_않았다고_알려준다() {
        assertThatThrownBy(() -> new JwtProvider(properties("${JWT_SECRET}", "shared-ledger"), clock))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("환경변수가 설정되지 않았습니다");
    }

    private static JwtProperties properties(String secret, String issuer) {
        return new JwtProperties(secret, issuer, Duration.ofMinutes(30), Duration.ofDays(14), Duration.ofSeconds(30));
    }

    private static String base64(String value) {
        return Base64.getEncoder().encodeToString(value.getBytes(StandardCharsets.UTF_8));
    }
}
