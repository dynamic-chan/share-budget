package com.sharedledger.domain.auth.oauth.service;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.Optional;

import javax.crypto.Mac;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.stereotype.Component;

import com.sharedledger.domain.auth.oauth.client.OAuthProperties;
import com.sharedledger.domain.auth.oauth.entity.OAuthProvider;
import com.sharedledger.global.security.JwtProperties;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.JwtParser;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;

/**
 * 간편 로그인 흐름에서 브라우저 쿠키에 잠깐 맡겨 두는 값 (서버 저장소 없이 서명으로 위조를 막는다).
 * <ul>
 *   <li>FlowState: 로그인 시작 ~ 콜백. state(위조 요청 방지) + PKCE code_verifier + 돌아갈 화면</li>
 *   <li>SignupTicket: 처음 온 사람의 콜백 ~ 가입 완료. 제공자 회원번호를 담는다</li>
 * </ul>
 * 서명 키는 JWT_SECRET 에서 용도별로 파생해, Access Token 과 서로 바꿔 쓸 수 없게 한다.
 */
@Component
public class OAuthFlowTokens {

    private static final String ISSUER = "shared-ledger/oauth";
    private static final String TYPE = "typ";
    private static final String TYPE_STATE = "state";
    private static final String TYPE_SIGNUP = "signup";
    private static final SecureRandom RANDOM = new SecureRandom();

    public enum Mode { LOGIN, LINK }

    /**
     * @param userId LINK 일 때 연결할 계정 (로그인한 사용자가 시작한 경우만)
     * @param next   완료 후 이동할 앱 안 경로
     */
    public record FlowState(OAuthProvider provider, String state, String codeVerifier, Mode mode, Long userId, String next) {
    }

    public record SignupTicket(OAuthProvider provider, String providerUserId, String verifiedEmail, String nickname, String next) {
    }

    private final OAuthProperties properties;
    private final Clock clock;
    private final SecretKey key;
    private final JwtParser parser;

    public OAuthFlowTokens(JwtProperties jwtProperties, OAuthProperties properties, Clock clock) {
        this.properties = properties;
        this.clock = clock;
        this.key = deriveKey(jwtProperties.secret());
        this.parser = Jwts.parser()
                .verifyWith(key)
                .requireIssuer(ISSUER)
                .clock(() -> Date.from(clock.instant()))
                .build();
    }

    private static SecretKey deriveKey(String base64Secret) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(Decoders.BASE64.decode(base64Secret), "HmacSHA256"));
            return Keys.hmacShaKeyFor(mac.doFinal("oauth-flow/v1".getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("간편 로그인 서명 키를 만들 수 없습니다.", e);
        }
    }

    // ------------------------------------------------------------------ 난수·PKCE

    /** state·code_verifier 용 난수 (32바이트, base64url 43자) */
    public static String randomToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /** PKCE S256: BASE64URL(SHA256(code_verifier)) */
    public static String codeChallenge(String codeVerifier) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(codeVerifier.getBytes(StandardCharsets.US_ASCII));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** 길이와 무관하게 같은 시간으로 비교 */
    public static boolean sameToken(String a, String b) {
        if (a == null || b == null) return false;
        return MessageDigest.isEqual(a.getBytes(StandardCharsets.UTF_8), b.getBytes(StandardCharsets.UTF_8));
    }

    // ------------------------------------------------------------------ 직렬화

    public String encode(FlowState s) {
        var builder = base(TYPE_STATE)
                .claim("prv", s.provider().name())
                .claim("st", s.state())
                .claim("cv", s.codeVerifier())
                .claim("md", s.mode().name())
                .claim("nx", s.next());
        if (s.userId() != null) builder.claim("uid", s.userId());
        return builder.compact();
    }

    public Optional<FlowState> decodeState(String token) {
        return parse(token, TYPE_STATE).map(c -> new FlowState(
                OAuthProvider.valueOf(c.get("prv", String.class)),
                c.get("st", String.class),
                c.get("cv", String.class),
                Mode.valueOf(c.get("md", String.class)),
                c.get("uid") == null ? null : ((Number) c.get("uid")).longValue(),
                c.get("nx", String.class)));
    }

    public String encode(SignupTicket t) {
        return base(TYPE_SIGNUP)
                .claim("prv", t.provider().name())
                .subject(t.providerUserId())
                .claim("em", t.verifiedEmail())
                .claim("nn", t.nickname())
                .claim("nx", t.next())
                .compact();
    }

    public Optional<SignupTicket> decodeTicket(String token) {
        return parse(token, TYPE_SIGNUP).map(c -> new SignupTicket(
                OAuthProvider.valueOf(c.get("prv", String.class)),
                c.getSubject(),
                c.get("em", String.class),
                c.get("nn", String.class),
                c.get("nx", String.class)));
    }

    private io.jsonwebtoken.JwtBuilder base(String type) {
        Instant now = clock.instant();
        return Jwts.builder()
                .issuer(ISSUER)
                .claim(TYPE, type)
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(properties.flowTtl())))
                .signWith(key);
    }

    private Optional<Claims> parse(String token, String expectedType) {
        if (token == null || token.isBlank()) return Optional.empty();
        try {
            Claims claims = parser.parseSignedClaims(token).getPayload();
            return expectedType.equals(claims.get(TYPE, String.class)) ? Optional.of(claims) : Optional.empty();
        } catch (JwtException | IllegalArgumentException | ClassCastException e) {
            return Optional.empty();
        }
    }
}
