package com.sharedledger.domain.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sharedledger.domain.auth.oauth.entity.OAuthProvider;
import com.sharedledger.domain.auth.oauth.entity.UserSocialAccount;
import com.sharedledger.domain.auth.oauth.repository.UserSocialAccountRepository;
import com.sharedledger.domain.auth.service.EmailVerificationMailer.EmailVerificationRequested;
import com.sharedledger.domain.auth.service.PasswordResetMailer.PasswordResetRequested;
import com.sharedledger.domain.user.repository.UserRepository;
import com.sharedledger.support.IntegrationTest;
import com.sharedledger.support.MutableClock;
import com.sharedledger.support.TestApi;
import com.sharedledger.support.TestEmailVerificationConfig.ToggleableEmailVerificationPolicy;

import jakarta.servlet.http.Cookie;

/**
 * 가입 이메일 인증 (D-50)과 만 14세 확인 (D-51).
 * 테스트 환경에는 SMTP 가 없어 인증을 받지 않으므로 이 클래스에서만 인증을 켠다.
 * 메일 내용 대신 서비스가 남기는 발송 이벤트(원문 토큰 포함)로 링크를 받는다.
 */
@IntegrationTest
@RecordApplicationEvents
class EmailVerificationIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private MutableClock clock;
    @Autowired private ApplicationEvents events;
    @Autowired private ToggleableEmailVerificationPolicy policy;
    @Autowired private UserRepository userRepository;
    @Autowired private UserSocialAccountRepository socialAccountRepository;

    private TestApi api;

    @BeforeEach
    void setUp() {
        api = new TestApi(mockMvc, objectMapper);
        policy.setRequired(true);
    }

    @AfterEach
    void tearDown() {
        policy.setRequired(false);
        clock.reset();
    }

    @Test
    void 가입하면_인증_메일을_보내고_인증_전에는_인증_화면에_필요한_API만_쓸_수_있다() throws Exception {
        Session s = signup("Pending");

        assertThat(s.user.get("emailVerified")).isEqualTo(false);
        assertThat(sentTo(s.email)).hasSize(1);

        authed(get("/api/v1/users/me"), s.token).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.emailVerified").value(false));
        authed(get("/api/v1/users/me/settings"), s.token).andExpect(status().isOk());
        authed(get("/api/v1/books"), s.token)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("EMAIL_NOT_VERIFIED"));
        // 로그인하지 않은 요청은 그대로 401
        mockMvc.perform(get("/api/v1/books")).andExpect(status().isUnauthorized());
    }

    @Test
    void 링크로_인증하고_토큰을_다시_받으면_모든_API를_쓸_수_있다() throws Exception {
        Session s = signup("Verify");

        confirm(lastToken(s.email)).andExpect(status().isOk());

        // 인증 전에 받은 Access Token 은 그대로 막혀 있고, 재발급하면 풀린다
        authed(get("/api/v1/books"), s.token).andExpect(status().isForbidden());
        MvcResult refreshed = mockMvc.perform(post("/api/v1/auth/refresh").cookie(s.refresh))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.user.emailVerified").value(true))
                .andReturn();
        authed(get("/api/v1/books"), TestApi.read(refreshed, "$.data.accessToken")).andExpect(status().isOk());
    }

    @Test
    void 인증_링크는_한_번만_쓸_수_있고_24시간이_지나면_만료된다() throws Exception {
        Session s = signup("Once");
        String token = lastToken(s.email);
        confirm(token).andExpect(status().isOk());
        confirm(token).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("EMAIL_VERIFICATION_TOKEN_INVALID"));

        Session late = signup("Late");
        clock.advance(Duration.ofHours(24).plusSeconds(1));
        confirm(lastToken(late.email)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("EMAIL_VERIFICATION_TOKEN_INVALID"));

        confirm("not-a-real-token").andExpect(status().isBadRequest());
    }

    @Test
    void 다시_보내기는_60초_간격과_시간당_5번을_지킨다() throws Exception {
        Session s = signup("Resend");

        resend(s.token)
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists(HttpHeaders.RETRY_AFTER))
                .andExpect(jsonPath("$.error.code").value("EMAIL_VERIFICATION_TOO_SOON"));

        for (int i = 0; i < 4; i++) {
            clock.advance(Duration.ofSeconds(61));
            resend(s.token).andExpect(status().isOk());
        }
        // 가입 1 + 다시 보내기 4 = 5
        assertThat(sentTo(s.email)).hasSize(5);

        clock.advance(Duration.ofSeconds(61));
        resend(s.token).andExpect(status().isTooManyRequests());
        assertThat(sentTo(s.email)).hasSize(5);
    }

    @Test
    void 새_링크로_인증하면_먼저_받은_링크도_더는_쓸_수_없다() throws Exception {
        Session s = signup("Twice");
        String first = lastToken(s.email);
        clock.advance(Duration.ofSeconds(61));
        resend(s.token).andExpect(status().isOk());
        String second = lastToken(s.email);

        confirm(second).andExpect(status().isOk());
        confirm(first).andExpect(status().isBadRequest());
    }

    @Test
    void 인증_전_계정으로_로그인하면_인증_메일을_보낸다() throws Exception {
        Session s = signup("Legacy");
        clock.advance(Duration.ofMinutes(5));

        relogin(s);

        assertThat(sentTo(s.email)).hasSize(2);
    }

    @Test
    void 인증_전_사용자는_이메일_지정_초대로_찾을_수_없다() throws Exception {
        policy.setRequired(false);
        var admin = api.signup("Admin");
        Long bookId = api.createSharedBook(admin, "여행");
        policy.setRequired(true);
        Session pending = signup("NotYet");

        api.post(admin, "/api/v1/books/{id}/invitations", Map.of("type", "USER", "email", pending.email), bookId)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("INVITEE_NOT_FOUND"));

        confirm(lastToken(pending.email)).andExpect(status().isOk());
        api.post(admin, "/api/v1/books/{id}/invitations", Map.of("type", "USER", "email", pending.email), bookId)
                .andExpect(status().isCreated());
    }

    @Test
    void 메일로_받은_재설정_링크로_비밀번호를_정하면_인증되고_인증_전에_붙은_소셜_로그인은_끊긴다() throws Exception {
        Session s = signup("Reclaim");
        // 이 기능 전에 남의 이메일로 가입해 소셜 로그인을 붙여 둔 경우
        var user = userRepository.findById(s.id).orElseThrow();
        socialAccountRepository.save(UserSocialAccount.link(user, OAuthProvider.KAKAO, "kakao-" + s.id, null, clock.instant()));

        mockMvc.perform(post("/api/v1/auth/password-reset/request").contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("email", s.email)))).andExpect(status().isOk());
        String resetToken = events.stream(PasswordResetRequested.class)
                .filter(e -> e.email().equals(s.email)).toList().getLast().rawToken();
        mockMvc.perform(post("/api/v1/auth/password-reset/confirm").contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("token", resetToken, "newPassword", "brandnew456"))))
                .andExpect(status().isOk());

        assertThat(userRepository.findById(s.id).orElseThrow().isEmailVerified()).isTrue();
        assertThat(socialAccountRepository.countByUserId(s.id)).isZero();
        // 인증 링크도 더는 쓸 수 없다
        confirm(lastToken(s.email)).andExpect(status().isBadRequest());
    }

    @Test
    void 만_14세_이상_확인이_없으면_가입할_수_없다() throws Exception {
        mockMvc.perform(post("/api/v1/auth/signup").contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", uniqueEmail("kid"), "password", TestApi.PASSWORD,
                                "nickname", "어린이", "agreedToTerms", true, "atLeast14", false))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.fieldErrors[0].field").value("atLeast14"));
    }

    @Test
    void 인증을_받지_않는_환경에서는_가입하자마자_인증된다() throws Exception {
        policy.setRequired(false);

        Session s = signup("DevMode");

        assertThat(s.user.get("emailVerified")).isEqualTo(true);
        assertThat(sentTo(s.email)).isEmpty();
        authed(get("/api/v1/books"), s.token).andExpect(status().isOk());
        // 나중에 SMTP 를 설정해도 이미 가입한 계정은 막히지 않는다
        policy.setRequired(true);
        assertThat(userRepository.findById(s.id).orElseThrow().isEmailVerified()).isTrue();
    }

    // ------------------------------------------------------------------ helpers

    private record Session(Long id, String email, String token, Cookie refresh, Map<String, Object> user) {
    }

    private Session signup(String nickname) throws Exception {
        String email = uniqueEmail(nickname);
        MvcResult result = mockMvc.perform(post("/api/v1/auth/signup").contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", email, "password", TestApi.PASSWORD,
                                "nickname", nickname, "agreedToTerms", true, "atLeast14", true))))
                .andExpect(status().isCreated())
                .andReturn();
        Map<String, Object> user = TestApi.read(result, "$.data.user");
        return new Session(((Number) user.get("id")).longValue(), email, TestApi.read(result, "$.data.accessToken"),
                result.getResponse().getCookie("sl_refresh"), user);
    }

    private void relogin(Session s) throws Exception {
        mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", s.email, "password", TestApi.PASSWORD))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.user.emailVerified").value(false));
    }

    private ResultActions authed(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request, String token)
            throws Exception {
        return mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
    }

    private ResultActions confirm(String token) throws Exception {
        return mockMvc.perform(post("/api/v1/auth/email-verification/confirm").contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("token", token))));
    }

    private ResultActions resend(String token) throws Exception {
        return authed(post("/api/v1/auth/email-verification/resend"), token);
    }

    private List<EmailVerificationRequested> sentTo(String email) {
        return events.stream(EmailVerificationRequested.class).filter(e -> e.email().equals(email)).toList();
    }

    private String lastToken(String email) {
        List<EmailVerificationRequested> sent = sentTo(email);
        assertThat(sent).as("인증 메일 발송").isNotEmpty();
        return sent.getLast().rawToken();
    }

    private static String uniqueEmail(String prefix) {
        return prefix.toLowerCase() + "-" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
    }
}
