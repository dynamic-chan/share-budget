package com.sharedledger.domain.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.util.MultiValueMap;
import org.springframework.web.util.UriComponentsBuilder;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sharedledger.domain.auth.oauth.client.OAuthClient.SocialProfile;
import com.sharedledger.domain.auth.oauth.entity.OAuthProvider;
import com.sharedledger.domain.auth.oauth.repository.UserSocialAccountRepository;
import com.sharedledger.domain.book.entity.BookType;
import com.sharedledger.domain.book.repository.BookRepository;
import com.sharedledger.support.FakeOAuthConfig.FakeOAuthClient;
import com.sharedledger.support.IntegrationTest;
import com.sharedledger.support.MutableClock;
import com.sharedledger.support.TestApi;
import com.sharedledger.support.TestApi.TestUser;

import jakarta.servlet.http.Cookie;

/**
 * 간편 로그인 (D-37·D-38). 가짜 제공자로 시작 → 동의 → 콜백 → 가입·로그인·연결 전 과정을 실제 API 로 검증한다.
 */
@IntegrationTest
class OAuthIntegrationTest {

    private static final String STATE_COOKIE = "sl_oauth_state";
    private static final String SIGNUP_COOKIE = "sl_oauth_signup";
    private static final String REFRESH_COOKIE = "sl_refresh";
    private static final String GOOGLE_HINT_COOKIE = "sl_oauth_hint_google";

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private MutableClock clock;
    @Autowired private UserSocialAccountRepository socialAccountRepository;
    @Autowired private BookRepository bookRepository;
    @Autowired @Qualifier("fakeKakao") private FakeOAuthClient kakao;
    @Autowired @Qualifier("fakeGoogle") private FakeOAuthClient google;

    @AfterEach
    void resetClock() {
        clock.reset();
    }

    /** 콜백까지 마친 결과: 앱 결과 화면 주소 + 응답 쿠키 */
    private record Callback(String location, MvcResult result) {
        Map<String, String> query() {
            MultiValueMap<String, String> params = UriComponentsBuilder.fromUriString(location).build().getQueryParams();
            return params.toSingleValueMap();
        }

        String status() {
            return query().get("status");
        }

        Cookie cookie(String name) {
            return result.getResponse().getCookie(name);
        }
    }

    // ------------------------------------------------------------------ 처음 가입 · 다시 로그인

    @Test
    void 처음_온_사람은_가입_화면을_거쳐_개인_가계부와_함께_가입되고_다음부터는_바로_로그인된다() throws Exception {
        String kakaoId = newId();
        String email = "kakao-" + kakaoId + "@example.com";

        Callback first = loginFlow(kakao, "kakao", new SocialProfile(kakaoId, email, "카카오닉"), "/invite/ABC123");
        assertThat(first.status()).isEqualTo("signup");
        assertThat(first.query()).containsEntry("next", "/invite/ABC123").containsEntry("provider", "kakao");
        assertThat(first.location()).startsWith("/oauth/result?");
        assertThat(first.cookie(REFRESH_COOKIE)).isNull();
        Cookie ticket = first.cookie(SIGNUP_COOKIE);
        assertThat(ticket).isNotNull();
        assertThat(ticket.isHttpOnly()).isTrue();

        // 가입 화면: 제공자가 확인한 이메일·닉네임 기본값 (회원번호는 내려가지 않는다)
        mockMvc.perform(get("/api/v1/auth/oauth/signup").cookie(ticket))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.provider").value("kakao"))
                .andExpect(jsonPath("$.data.email").value(email))
                .andExpect(jsonPath("$.data.nickname").value("카카오닉"))
                .andExpect(jsonPath("$.data.next").value("/invite/ABC123"))
                .andExpect(jsonPath("$.data.providerUserId").doesNotExist());

        MvcResult signup = signup(ticket, "새가입자", true)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.user.email").value(email))
                .andExpect(jsonPath("$.data.user.nickname").value("새가입자"))
                .andExpect(jsonPath("$.data.user.hasPassword").value(false))
                .andReturn();
        assertThat(signup.getResponse().getCookie(REFRESH_COOKIE)).isNotNull();
        assertThat(signup.getResponse().getCookie(SIGNUP_COOKIE).getMaxAge()).isZero();

        // 핵심 정책 1: 개인 가계부 자동 생성
        Long userId = TestApi.longValue(signup, "$.data.user.id");
        assertThat(bookRepository.findByOwnerIdAndTypeAndDeletedAtIsNull(userId, BookType.PERSONAL)).isPresent();

        // 다시 오면 가입 화면 없이 로그인 (Refresh 쿠키만, 주소에 토큰 없음)
        Callback again = loginFlow(kakao, "kakao", new SocialProfile(kakaoId, email, "카카오닉"), null);
        assertThat(again.status()).isEqualTo("success");
        assertThat(again.query()).containsEntry("next", "/").doesNotContainKeys("token", "accessToken");
        assertThat(again.cookie(REFRESH_COOKIE)).isNotNull();
        assertThat(again.cookie(STATE_COOKIE).getMaxAge()).isZero();
    }

    @Test
    void 같은_가입_티켓을_두_번_써도_계정은_하나만_생긴다() throws Exception {
        Callback callback = loginFlow(google, "google", new SocialProfile(newId(), null, "구글"), null);
        Cookie ticket = callback.cookie(SIGNUP_COOKIE);

        signup(ticket, "한번만", true).andExpect(status().isCreated());
        signup(ticket, "두번째", true)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("OAUTH_ALREADY_LINKED"));
    }

    @Test
    void 이메일을_주지_않는_제공자_계정도_가입할_수_있다_D38() throws Exception {
        Callback callback = loginFlow(kakao, "kakao", new SocialProfile(newId(), null, null), null);

        mockMvc.perform(get("/api/v1/auth/oauth/signup").cookie(callback.cookie(SIGNUP_COOKIE)))
                .andExpect(jsonPath("$.data.email").isEmpty())
                .andExpect(jsonPath("$.data.nickname").isEmpty());
        signup(callback.cookie(SIGNUP_COOKIE), "이메일없음", true)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.user.email").isEmpty());
    }

    @Test
    void 약관에_동의하지_않거나_티켓이_없거나_만료되면_가입할_수_없다() throws Exception {
        Callback callback = loginFlow(kakao, "kakao", new SocialProfile(newId(), null, "닉"), null);
        Cookie ticket = callback.cookie(SIGNUP_COOKIE);

        signup(ticket, "닉", false).andExpect(status().isBadRequest());
        signup(null, "닉", true)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("OAUTH_SIGNUP_EXPIRED"));

        clock.advance(Duration.ofMinutes(11));
        signup(ticket, "닉", true)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("OAUTH_SIGNUP_EXPIRED"));
    }

    @Test
    void 확인된_이메일이_기존_계정과_같아도_자동으로_합치지_않는다_D37() throws Exception {
        TestUser existing = api().signup("Existing");

        Callback callback = loginFlow(google, "google", new SocialProfile(newId(), existing.email(), "남"), null);

        assertThat(callback.status()).isEqualTo("error");
        assertThat(callback.query()).containsEntry("code", "OAUTH_EMAIL_IN_USE");
        assertThat(callback.cookie(REFRESH_COOKIE)).isNull();
        assertThat(callback.cookie(SIGNUP_COOKIE)).isNull();
    }

    // ------------------------------------------------------------------ 위조·취소·리다이렉트

    @Test
    void state_가_다르거나_흐름_쿠키가_없으면_거부한다() throws Exception {
        MvcResult start = authorize("kakao", null);
        String state = stateOf(start);
        String code = kakao.approve(state, new SocialProfile(newId(), null, "x"));

        Callback wrongState = callback("kakao", code, "forged-state", start.getResponse().getCookie(STATE_COOKIE), null);
        assertThat(wrongState.query()).containsEntry("status", "error").containsEntry("code", "OAUTH_STATE_INVALID");

        Callback noCookie = callback("kakao", code, state, null, null);
        assertThat(noCookie.query()).containsEntry("code", "OAUTH_STATE_INVALID");

        // 다른 제공자의 흐름 쿠키로는 쓸 수 없다
        Callback otherProvider = callback("google", code, state, start.getResponse().getCookie(STATE_COOKIE), null);
        assertThat(otherProvider.query()).containsEntry("code", "OAUTH_STATE_INVALID");
    }

    @Test
    void 다른_흐름에서_받은_인가_코드는_PKCE_검증에_실패한다() throws Exception {
        MvcResult mine = authorize("kakao", null);
        MvcResult attacker = authorize("kakao", null);
        // 공격자 흐름에서 발급된 코드를 내 state·쿠키(=내 code_verifier)로 제출
        String attackerCode = kakao.approve(stateOf(attacker), new SocialProfile(newId(), null, "x"));

        Callback result = callback("kakao", attackerCode, stateOf(mine), mine.getResponse().getCookie(STATE_COOKIE), null);

        assertThat(result.query()).containsEntry("code", "OAUTH_PROVIDER_ERROR");
        assertThat(result.cookie(REFRESH_COOKIE)).isNull();
    }

    @Test
    void 동의_화면에서_취소하면_취소_결과로_돌아간다() throws Exception {
        MvcResult start = authorize("google", "/books");
        Callback result = callback("google", null, stateOf(start), start.getResponse().getCookie(STATE_COOKIE), "access_denied");

        assertThat(result.query()).containsEntry("code", "OAUTH_CANCELLED").containsEntry("next", "/books");
    }

    @Test
    void 돌아갈_경로는_앱_안의_상대_경로만_허용한다() throws Exception {
        for (String evil : new String[] {"//evil.example", "https://evil.example", "/\\evil.example", "javascript:alert(1)"}) {
            Callback callback = loginFlow(kakao, "kakao", new SocialProfile(newId(), null, "x"), evil);
            assertThat(callback.query()).as(evil).containsEntry("next", "/");
        }
    }

    @Test
    void 키가_없거나_모르는_제공자는_오류_결과로_돌아간다() throws Exception {
        MvcResult result = mockMvc.perform(get("/api/v1/auth/oauth/naver/authorize"))
                .andExpect(status().isFound()).andReturn();
        assertThat(result.getResponse().getRedirectedUrl()).contains("code=OAUTH_PROVIDER_DISABLED");

        mockMvc.perform(get("/api/v1/auth/oauth/providers"))
                .andExpect(jsonPath("$.data[*].provider").value(org.hamcrest.Matchers.contains("kakao", "google")));
    }

    // ------------------------------------------------------------------ 연결 · 해제

    @Test
    void 기존_계정에_카카오를_연결하면_카카오로도_같은_계정에_로그인된다() throws Exception {
        TestUser user = api().signup("Linker");
        String kakaoId = newId();

        Callback linked = linkFlow(user, kakao, "kakao", new SocialProfile(kakaoId, "other-" + kakaoId + "@example.com", "k"));
        assertThat(linked.query()).containsEntry("status", "linked").containsEntry("next", "/settings");

        mockMvc.perform(get("/api/v1/users/me/social-accounts").header(HttpHeaders.AUTHORIZATION, user.bearer()))
                .andExpect(jsonPath("$.data.hasPassword").value(true))
                .andExpect(jsonPath("$.data.providers[?(@.provider == 'kakao')].linked").value(true))
                .andExpect(jsonPath("$.data.providers[?(@.provider == 'google')].linked").value(false));

        Callback login = loginFlow(kakao, "kakao", new SocialProfile(kakaoId, null, "k"), null);
        assertThat(login.status()).isEqualTo("success");
        MvcResult refreshed = mockMvc.perform(post("/api/v1/auth/refresh").cookie(login.cookie(REFRESH_COOKIE)))
                .andExpect(status().isOk()).andReturn();
        assertThat(TestApi.longValue(refreshed, "$.data.user.id")).isEqualTo(user.id());
    }

    @Test
    void 다른_계정에_연결된_소셜_계정이나_같은_제공자_두_번째_계정은_연결할_수_없다() throws Exception {
        TestUser owner = api().signup("Owner");
        TestUser other = api().signup("Other");
        String kakaoId = newId();
        linkFlow(owner, kakao, "kakao", new SocialProfile(kakaoId, null, "k"));

        Callback taken = linkFlow(other, kakao, "kakao", new SocialProfile(kakaoId, null, "k"));
        assertThat(taken.query()).containsEntry("code", "OAUTH_ALREADY_LINKED");

        Callback second = linkFlow(owner, kakao, "kakao", new SocialProfile(newId(), null, "k2"));
        assertThat(second.query()).containsEntry("code", "OAUTH_PROVIDER_ALREADY_LINKED");
    }

    @Test
    void 연결_시작은_로그인이_필요하다() throws Exception {
        mockMvc.perform(post("/api/v1/users/me/social-accounts/kakao/link"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void 비밀번호가_없는_계정의_마지막_로그인_수단은_해제할_수_없고_비밀번호를_만들면_해제된다() throws Exception {
        String kakaoId = newId();
        String token = socialSignup(kakao, "kakao", new SocialProfile(kakaoId, "solo-" + kakaoId + "@example.com", "솔로"));

        mockMvc.perform(delete("/api/v1/users/me/social-accounts/kakao").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("LAST_LOGIN_METHOD"));

        // 비밀번호가 없으면 변경 대신 만들기
        mockMvc.perform(patchJson("/api/v1/users/me/password", token, Map.of("currentPassword", "x", "newPassword", "newpass123")))
                .andExpect(jsonPath("$.error.code").value("PASSWORD_NOT_SET"));
        MvcResult created = mockMvc.perform(postJson("/api/v1/users/me/password", token, Map.of("newPassword", "newpass123")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.user.hasPassword").value(true))
                .andReturn();
        String newToken = TestApi.read(created, "$.data.accessToken");
        mockMvc.perform(postJson("/api/v1/users/me/password", newToken, Map.of("newPassword", "another123")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("PASSWORD_ALREADY_SET"));

        mockMvc.perform(delete("/api/v1/users/me/social-accounts/kakao").header(HttpHeaders.AUTHORIZATION, "Bearer " + newToken))
                .andExpect(status().isOk());
        assertThat(socialAccountRepository.findByProviderAndProviderUserId(OAuthProvider.KAKAO, kakaoId)).isEmpty();
        awaitUnlinked(kakao, kakaoId);
    }

    @Test
    void 이메일이_없는_계정은_비밀번호를_만들_수_없고_마지막_연결도_해제할_수_없다_D38() throws Exception {
        String token = socialSignup(google, "google", new SocialProfile(newId(), null, "무메일"));

        mockMvc.perform(postJson("/api/v1/users/me/password", token, Map.of("newPassword", "newpass123")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("PASSWORD_REQUIRES_EMAIL"));
        mockMvc.perform(delete("/api/v1/users/me/social-accounts/google").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("LAST_LOGIN_METHOD"));
    }

    @Test
    void 소셜_전용_계정은_이메일과_어떤_비밀번호로도_로그인되지_않는다() throws Exception {
        String id = newId();
        String email = "pwless-" + id + "@example.com";
        socialSignup(google, "google", new SocialProfile(id, email, "pw없음"));

        for (String password : new String[] {"timing-equalizer-not-a-real-password", "", "secret123"}) {
            mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of("email", email, "password", password))))
                    .andExpect(result -> assertThat(result.getResponse().getStatus()).isIn(400, 401));
        }
    }

    @Test
    void 소셜_전용_계정은_비밀번호_없이_탈퇴하고_회원번호는_지워진다() throws Exception {
        String kakaoId = newId();
        String token = socialSignup(kakao, "kakao", new SocialProfile(kakaoId, null, "탈퇴자"));

        mockMvc.perform(withBody(delete("/api/v1/users/me"), token, Map.of()))
                .andExpect(status().isOk());

        assertThat(socialAccountRepository.findByProviderAndProviderUserId(OAuthProvider.KAKAO, kakaoId)).isEmpty();
        awaitUnlinked(kakao, kakaoId);
        // 같은 카카오 계정으로 다시 오면 새로 가입하는 사람으로 본다
        assertThat(loginFlow(kakao, "kakao", new SocialProfile(kakaoId, null, "x"), null).status()).isEqualTo("signup");
    }

    @Test
    void 비밀번호가_있는_계정의_탈퇴는_여전히_비밀번호가_필요하다() throws Exception {
        TestUser user = api().signup("NeedsPw");
        mockMvc.perform(withBody(delete("/api/v1/users/me"), user.token(), Map.of()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("PASSWORD_MISMATCH"));
    }

    // ------------------------------------------------------------------ 이 기기에서 로그인했던 계정으로 바로

    @Test
    void 구글로_가입하거나_로그인하면_이_기기에_그_계정을_기억하고_다음_시작은_그_계정으로_바로_간다() throws Exception {
        String sub = newId();
        Callback first = loginFlow(google, "google", new SocialProfile(sub, null, "기억"), null);
        assertThat(first.status()).isEqualTo("signup");
        assertThat(first.cookie(GOOGLE_HINT_COOKIE)).as("가입을 마치기 전에는 기억하지 않는다").isNull();

        MvcResult signedUp = signup(first.cookie(SIGNUP_COOKIE), "기억", true).andExpect(status().isCreated()).andReturn();
        assertHint(signedUp.getResponse().getCookie(GOOGLE_HINT_COOKIE), sub);

        Callback login = loginFlow(google, "google", new SocialProfile(sub, null, "기억"), null);
        assertThat(login.status()).isEqualTo("success");
        Cookie hint = login.cookie(GOOGLE_HINT_COOKIE);
        assertHint(hint, sub);

        // 다음 시작: 기억한 계정으로 바로 (계정 선택 화면 없음)
        Map<String, String> remembered = authorizeQuery(authorize("google", null, null, hint));
        assertThat(remembered).containsEntry("login_hint", sub).doesNotContainKey("prompt");

        // 다른 계정으로: 기억한 계정이 있어도 계정 선택 화면
        Map<String, String> choose = authorizeQuery(authorize("google", null, "choose", hint));
        assertThat(choose).containsEntry("prompt", "select_account").doesNotContainKey("login_hint");

        // 기억한 계정이 없으면 제공자 기본 동작
        assertThat(authorizeQuery(authorize("google", null, null))).doesNotContainKeys("login_hint", "prompt");
    }

    @Test
    void 형식이_이상한_기억_쿠키는_무시한다() throws Exception {
        Cookie forged = new Cookie(GOOGLE_HINT_COOKIE, "a@b.com&prompt=none");
        assertThat(authorizeQuery(authorize("google", null, null, forged))).doesNotContainKeys("login_hint", "prompt");
    }

    @Test
    void 카카오는_계정을_기억하지_않는다() throws Exception {
        String kakaoId = newId();
        socialSignup(kakao, "kakao", new SocialProfile(kakaoId, null, "카"));
        Callback login = loginFlow(kakao, "kakao", new SocialProfile(kakaoId, null, "카"), null);

        assertThat(login.status()).isEqualTo("success");
        assertThat(login.cookie("sl_oauth_hint_kakao")).isNull();
        assertThat(login.cookie(GOOGLE_HINT_COOKIE)).isNull();
    }

    @Test
    void 구글을_연결할_때는_항상_계정_선택_화면을_띄우고_연결한_계정을_기억한다() throws Exception {
        TestUser user = api().signup("GoogleLinker");
        String sub = newId();
        MvcResult start = mockMvc.perform(postJson("/api/v1/users/me/social-accounts/google/link", user.token(), Map.of())
                        .cookie(new Cookie(GOOGLE_HINT_COOKIE, "someone-else")))
                .andExpect(status().isOk()).andReturn();
        String url = TestApi.read(start, "$.data.authorizationUrl");
        Map<String, String> query = UriComponentsBuilder.fromUriString(url).build().getQueryParams().toSingleValueMap();
        assertThat(query).containsEntry("prompt", "select_account").doesNotContainKey("login_hint");

        Callback linked = callback("google", google.approve(query.get("state"), new SocialProfile(sub, null, "g")),
                query.get("state"), start.getResponse().getCookie(STATE_COOKIE), null);
        assertThat(linked.status()).isEqualTo("linked");
        assertHint(linked.cookie(GOOGLE_HINT_COOKIE), sub);
    }

    private static void assertHint(Cookie hint, String providerUserId) {
        assertThat(hint).isNotNull();
        assertThat(hint.getValue()).isEqualTo(providerUserId);
        assertThat(hint.isHttpOnly()).isTrue();
        assertThat(hint.getPath()).isEqualTo("/api/v1/auth/oauth");
        assertThat(hint.getMaxAge()).isEqualTo((int) Duration.ofDays(180).toSeconds());
    }

    private static Map<String, String> authorizeQuery(MvcResult start) {
        return UriComponentsBuilder.fromUriString(start.getResponse().getRedirectedUrl()).build().getQueryParams().toSingleValueMap();
    }

    // ------------------------------------------------------------------ 흐름 도우미

    private TestApi api() {
        return new TestApi(mockMvc, objectMapper);
    }

    private static String newId() {
        return UUID.randomUUID().toString().substring(0, 12);
    }

    private MvcResult authorize(String provider, String next) throws Exception {
        return authorize(provider, next, null);
    }

    private MvcResult authorize(String provider, String next, String account, Cookie... cookies) throws Exception {
        var request = get("/api/v1/auth/oauth/{provider}/authorize", provider);
        if (next != null) request.param("next", next);
        if (account != null) request.param("account", account);
        if (cookies.length > 0) request.cookie(cookies);
        MvcResult result = mockMvc.perform(request).andExpect(status().isFound()).andReturn();
        Cookie stateCookie = result.getResponse().getCookie(STATE_COOKIE);
        assertThat(stateCookie).isNotNull();
        assertThat(stateCookie.isHttpOnly()).isTrue();
        assertThat(stateCookie.getPath()).isEqualTo("/api/v1/auth/oauth");
        return result;
    }

    private static String stateOf(MvcResult start) {
        String location = start.getResponse().getRedirectedUrl();
        return UriComponentsBuilder.fromUriString(location).build().getQueryParams().getFirst("state");
    }

    private Callback callback(String provider, String code, String state, Cookie stateCookie, String error) throws Exception {
        var request = get("/api/v1/auth/oauth/{provider}/callback", provider);
        if (code != null) request.param("code", code);
        if (state != null) request.param("state", state);
        if (error != null) request.param("error", error);
        if (stateCookie != null) request.cookie(stateCookie);
        MvcResult result = mockMvc.perform(request).andExpect(status().isFound()).andReturn();
        return new Callback(result.getResponse().getRedirectedUrl(), result);
    }

    private Callback loginFlow(FakeOAuthClient client, String provider, SocialProfile profile, String next) throws Exception {
        MvcResult start = authorize(provider, next);
        String state = stateOf(start);
        return callback(provider, client.approve(state, profile), state, start.getResponse().getCookie(STATE_COOKIE), null);
    }

    private Callback linkFlow(TestUser user, FakeOAuthClient client, String provider, SocialProfile profile) throws Exception {
        MvcResult start = mockMvc.perform(postJson("/api/v1/users/me/social-accounts/" + provider + "/link", user.token(), Map.of()))
                .andExpect(status().isOk()).andReturn();
        String url = TestApi.read(start, "$.data.authorizationUrl");
        String state = UriComponentsBuilder.fromUriString(url).build().getQueryParams().getFirst("state");
        return callback(provider, client.approve(state, profile), state, start.getResponse().getCookie(STATE_COOKIE), null);
    }

    /** 가입까지 마치고 Access Token 을 돌려준다 */
    private String socialSignup(FakeOAuthClient client, String provider, SocialProfile profile) throws Exception {
        Callback callback = loginFlow(client, provider, profile, null);
        assertThat(callback.status()).isEqualTo("signup");
        MvcResult result = signup(callback.cookie(SIGNUP_COOKIE), profile.nickname() == null ? "닉네임" : profile.nickname(), true)
                .andExpect(status().isCreated()).andReturn();
        return TestApi.read(result, "$.data.accessToken");
    }

    private org.springframework.test.web.servlet.ResultActions signup(Cookie ticket, String nickname, boolean agreed) throws Exception {
        var request = post("/api/v1/auth/oauth/signup").contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("nickname", nickname, "agreedToTerms", agreed, "atLeast14", true)));
        if (ticket != null) request.cookie(ticket);
        return mockMvc.perform(request);
    }

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder postJson(String url, String token, Object body)
            throws Exception {
        return withBody(post(url), token, body);
    }

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder patchJson(String url, String token, Object body)
            throws Exception {
        return withBody(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch(url), token, body);
    }

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder withBody(
            org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder builder, String token, Object body) throws Exception {
        return builder.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body));
    }

    /** 제공자 연결 끊기는 커밋 후 비동기로 일어난다 */
    private static void awaitUnlinked(FakeOAuthClient client, String providerUserId) throws InterruptedException {
        long deadline = System.nanoTime() + Duration.ofSeconds(5).toNanos();
        while (!client.unlinked().contains(providerUserId) && System.nanoTime() < deadline) {
            Thread.sleep(50);
        }
        assertThat(client.unlinked()).contains(providerUserId);
    }
}
