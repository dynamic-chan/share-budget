package com.sharedledger.global.security;

import java.time.Clock;
import java.time.Instant;
import java.util.Date;
import java.util.Optional;

import javax.crypto.SecretKey;

import org.springframework.stereotype.Component;

import com.sharedledger.domain.user.entity.UserRole;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.JwtParser;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;

/** Access Token(JWT, HMAC-SHA) 발급·검증. Refresh Token 은 JWT 가 아닌 불투명 난수다. */
@Component
public class JwtProvider {

    private static final int MIN_SECRET_BYTES = 32;
    private static final String ROLE_CLAIM = "role";
    /** 이메일 인증을 마쳤는지 (D-50). 이 값이 없는 예전 토큰은 인증된 것으로 본다 — 길어야 Access Token 수명 동안 */
    private static final String EMAIL_VERIFIED_CLAIM = "ev";

    private final JwtProperties properties;
    private final Clock clock;
    private final SecretKey key;
    private final JwtParser parser;

    public JwtProvider(JwtProperties properties, Clock clock) {
        this.properties = properties;
        this.clock = clock;
        this.key = buildKey(properties.secret());
        this.parser = Jwts.parser()
                .verifyWith(key)
                .requireIssuer(properties.issuer())
                .clock(() -> Date.from(clock.instant()))
                .build();
    }

    private static SecretKey buildKey(String base64Secret) {
        // 환경변수가 없으면 Spring 이 "${JWT_SECRET}" 를 글자 그대로 넘기므로 따로 알려 준다
        if (base64Secret == null || base64Secret.isBlank() || base64Secret.startsWith("${")) {
            throw new IllegalStateException("JWT_SECRET 환경변수가 설정되지 않았습니다. 예: openssl rand -base64 48");
        }
        byte[] bytes;
        try {
            bytes = Decoders.BASE64.decode(base64Secret);
        } catch (RuntimeException e) {
            throw new IllegalStateException("JWT_SECRET 은 Base64 로 인코딩된 값이어야 합니다.", e);
        }
        if (bytes.length < MIN_SECRET_BYTES) {
            throw new IllegalStateException("JWT_SECRET 은 256bit(32바이트) 이상이어야 합니다. 예: openssl rand -base64 48");
        }
        return Keys.hmacShaKeyFor(bytes);
    }

    public String createAccessToken(Long userId, UserRole role, boolean emailVerified) {
        Instant now = clock.instant();
        return Jwts.builder()
                .issuer(properties.issuer())
                .subject(String.valueOf(userId))
                .claim(ROLE_CLAIM, role.name())
                .claim(EMAIL_VERIFIED_CLAIM, emailVerified)
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(properties.accessTtl())))
                .signWith(key)
                .compact();
    }

    /** 서명·발급자·만료를 검증한다. 하나라도 실패하면 empty (사유는 노출하지 않는다). */
    public Optional<AuthUser> parse(String token) {
        try {
            Claims claims = parser.parseSignedClaims(token).getPayload();
            Boolean emailVerified = claims.get(EMAIL_VERIFIED_CLAIM, Boolean.class);
            return Optional.of(new AuthUser(
                    Long.valueOf(claims.getSubject()),
                    UserRole.valueOf(claims.get(ROLE_CLAIM, String.class)),
                    emailVerified == null || emailVerified));
        } catch (JwtException | IllegalArgumentException | NullPointerException e) {
            return Optional.empty();
        }
    }

    public long accessTtlSeconds() {
        return properties.accessTtl().toSeconds();
    }
}
