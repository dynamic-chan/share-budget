package com.sharedledger.domain.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sharedledger.domain.auth.service.EmailVerificationMailer.EmailVerificationRequested;
import com.sharedledger.domain.auth.service.EmailVerificationMailer.Kind;
import com.sharedledger.domain.auth.service.UnverifiedAccountCleanupService;
import com.sharedledger.domain.user.entity.User;
import com.sharedledger.domain.user.repository.UserRepository;
import com.sharedledger.support.IntegrationTest;
import com.sharedledger.support.MutableClock;
import com.sharedledger.support.TestApi;
import com.sharedledger.support.TestEmailVerificationConfig.ToggleableEmailVerificationPolicy;

/**
 * 미인증 계정 정리 (D-53). 이메일로 새로 가입한 계정은 7일 안에 인증하지 않으면 지우고, 2일 전에 마지막 안내를 보낸다.
 * 이 기능 전에 가입한 미인증 계정(기한 없음)은 인증 요청 메일만 한 번 보내고 지우지 않는다.
 * 테스트에서는 1시간 주기 작업을 끄고 정리 서비스를 직접 부른다.
 */
@IntegrationTest
@RecordApplicationEvents
class UnverifiedAccountCleanupIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private MutableClock clock;
    @Autowired private ApplicationEvents events;
    @Autowired private ToggleableEmailVerificationPolicy policy;
    @Autowired private UserRepository userRepository;
    @Autowired private UnverifiedAccountCleanupService cleanup;
    @Autowired private JdbcTemplate jdbc;

    @BeforeEach
    void setUp() {
        policy.setRequired(true);
    }

    @AfterEach
    void tearDown() {
        policy.setRequired(false);
        clock.reset();
    }

    @Test
    void 가입하면_인증_기한이_정해지고_인증_메일과_내_정보에_보인다() throws Exception {
        Instant before = clock.instant();
        Session s = signup("Deadline");

        Instant deadline = userRepository.findById(s.id).orElseThrow().getEmailVerificationDeadline();
        assertThat(deadline).isBetween(before.plus(Duration.ofDays(7)), clock.instant().plus(Duration.ofDays(7)));
        assertThat(sentTo(s.email)).singleElement().satisfies(e -> {
            assertThat(e.kind()).isEqualTo(Kind.VERIFY);
            // DB 는 마이크로초까지 저장한다
            assertThat(e.deadline()).isCloseTo(deadline, within(1, ChronoUnit.MILLIS));
        });
        authed(get("/api/v1/users/me"), s.token).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.emailVerificationDeadline").value(deadline.toString()));

        confirm(sentTo(s.email).getLast().rawToken()).andExpect(status().isOk());
        authed(get("/api/v1/users/me"), s.token)
                .andExpect(jsonPath("$.data.emailVerificationDeadline").value((Object) null));
    }

    @Test
    void 기한_2일_전부터_마지막_안내를_한_번만_보낸다() throws Exception {
        Session s = signup("Remind");

        clock.advance(Duration.ofDays(4));
        runUntilIdle();
        assertThat(kinds(s.email)).containsExactly(Kind.VERIFY);

        clock.advance(Duration.ofDays(1).plusMinutes(1));
        runUntilIdle();
        assertThat(kinds(s.email)).containsExactly(Kind.VERIFY, Kind.FINAL_REMINDER);
        EmailVerificationRequested reminder = sentTo(s.email).getLast();
        assertThat(reminder.deadline()).isEqualTo(userRepository.findById(s.id).orElseThrow().getEmailVerificationDeadline());

        clock.advance(Duration.ofHours(1));
        runUntilIdle();
        assertThat(kinds(s.email)).hasSize(2);

        // 마지막 안내 링크로도 인증할 수 있다
        confirm(reminder.rawToken()).andExpect(status().isOk());
    }

    @Test
    void 기한이_지나면_계정을_지우고_같은_이메일로_다시_가입할_수_있다() throws Exception {
        Session s = signup("Expire");

        clock.advance(Duration.ofDays(7).minusMinutes(1));
        runUntilIdle();
        assertThat(userRepository.findById(s.id).orElseThrow().isActive()).isTrue();

        clock.advance(Duration.ofMinutes(2));
        runUntilIdle();

        User deleted = userRepository.findById(s.id).orElseThrow();
        assertThat(deleted.isActive()).isFalse();
        assertThat(deleted.getEmail()).isNotEqualTo(s.email);
        assertThat(jdbc.queryForObject("select count(*) from ledger.books b join ledger.book_members m on m.book_id = b.id "
                + "where m.user_id = ? and b.deleted_at is null", Integer.class, s.id)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from ledger.audit_logs where action = ? and actor_id = ?",
                Integer.class, "USER_DELETED_UNVERIFIED", s.id)).isEqualTo(1);

        mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", s.email, "password", TestApi.PASSWORD))))
                .andExpect(status().isUnauthorized());
        authed(get("/api/v1/users/me"), s.token).andExpect(status().isUnauthorized());

        signup(s.email, "Again");
    }

    @Test
    void 인증한_계정은_기한이_지나도_지우지_않는다() throws Exception {
        Session s = signup("Verified");
        confirm(sentTo(s.email).getLast().rawToken()).andExpect(status().isOk());

        clock.advance(Duration.ofDays(30));
        runUntilIdle();

        assertThat(userRepository.findById(s.id).orElseThrow().isActive()).isTrue();
        assertThat(kinds(s.email)).containsExactly(Kind.VERIFY);
    }

    @Test
    void 이_기능_전에_가입한_미인증_계정은_안내만_한_번_보내고_지우지_않는다() throws Exception {
        Session s = signup("Legacy");
        jdbc.update("update ledger.users set email_verification_deadline = null where id = ?", s.id);
        authed(get("/api/v1/users/me"), s.token)
                .andExpect(jsonPath("$.data.emailVerificationDeadline").value((Object) null));

        runUntilIdle();
        assertThat(kinds(s.email)).containsExactly(Kind.VERIFY, Kind.EXISTING_ACCOUNT_NOTICE);
        assertThat(sentTo(s.email).getLast().deadline()).isNull();

        clock.advance(Duration.ofDays(60));
        runUntilIdle();
        assertThat(kinds(s.email)).hasSize(2);
        assertThat(userRepository.findById(s.id).orElseThrow().isActive()).isTrue();
    }

    @Test
    void 인증을_받지_않는_환경에서는_아무것도_하지_않는다() throws Exception {
        Session s = signup("Off");
        policy.setRequired(false);

        clock.advance(Duration.ofDays(30));
        assertThat(cleanup.runOnce()).isEqualTo(new UnverifiedAccountCleanupService.Result(0, 0));
        assertThat(userRepository.findById(s.id).orElseThrow().isActive()).isTrue();
    }

    // ------------------------------------------------------------------ helpers

    private record Session(Long id, String email, String token) {
    }

    /** 다른 테스트가 남긴 계정 때문에 한 번에 다 처리되지 않을 수 있어 할 일이 없을 때까지 돌린다 */
    private void runUntilIdle() {
        for (int i = 0; i < 20; i++) {
            UnverifiedAccountCleanupService.Result r = cleanup.runOnce();
            if (r.reminded() == 0 && r.deleted() == 0) {
                return;
            }
        }
    }

    private Session signup(String nickname) throws Exception {
        return signup(nickname.toLowerCase() + "-" + UUID.randomUUID().toString().substring(0, 8) + "@example.com", nickname);
    }

    private Session signup(String email, String nickname) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/signup").contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", email, "password", TestApi.PASSWORD,
                                "nickname", nickname, "agreedToTerms", true, "atLeast14", true))))
                .andExpect(status().isCreated())
                .andReturn();
        Map<String, Object> user = TestApi.read(result, "$.data.user");
        return new Session(((Number) user.get("id")).longValue(), email, TestApi.read(result, "$.data.accessToken"));
    }

    private ResultActions authed(MockHttpServletRequestBuilder request, String token) throws Exception {
        return mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
    }

    private ResultActions confirm(String token) throws Exception {
        return mockMvc.perform(post("/api/v1/auth/email-verification/confirm").contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("token", token))));
    }

    private List<EmailVerificationRequested> sentTo(String email) {
        return events.stream(EmailVerificationRequested.class).filter(e -> e.email().equals(email)).toList();
    }

    private List<Kind> kinds(String email) {
        return sentTo(email).stream().map(EmailVerificationRequested::kind).toList();
    }
}
