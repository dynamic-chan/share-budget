package com.sharedledger.domain.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sharedledger.domain.auth.service.PasswordResetMailer.PasswordResetRequested;
import com.sharedledger.domain.user.entity.LegalTerms;
import com.sharedledger.domain.user.repository.UserRepository;
import com.sharedledger.support.IntegrationTest;
import com.sharedledger.support.MutableClock;
import com.sharedledger.support.TestApi;
import com.sharedledger.support.TestApi.TestUser;

import jakarta.servlet.http.Cookie;

/**
 * 비밀번호 재설정(D-31)과 가입 약관 동의(D-32).
 * 메일 내용 대신 서비스가 남기는 발송 이벤트(원문 토큰 포함)로 링크를 받는다.
 */
@IntegrationTest
@RecordApplicationEvents
class PasswordResetIntegrationTest {

    private static final String NEW_PASSWORD = "brandnew456";

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private MutableClock clock;
    @Autowired private UserRepository userRepository;
    @Autowired private ApplicationEvents events;

    private TestUser user;

    @BeforeEach
    void setUp() throws Exception {
        user = new TestApi(mockMvc, objectMapper).signup("Reset");
    }

    @AfterEach
    void resetClock() {
        clock.reset();
    }

    @Test
    void 가입된_이메일이면_링크를_보내고_새_비밀번호로만_로그인된다() throws Exception {
        requestReset(user.email()).andExpect(status().isOk());
        String token = sentToken(user.email());

        confirm(token, NEW_PASSWORD).andExpect(status().isOk());

        login(user.email(), TestApi.PASSWORD, "10.9.0.1").andExpect(status().isUnauthorized());
        login(user.email(), NEW_PASSWORD, "10.9.0.1").andExpect(status().isOk());
    }

    @Test
    void 없는_이메일도_같은_응답이고_메일은_보내지_않는다() throws Exception {
        requestReset("nobody-reset@example.com")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));

        assertThat(sentTo("nobody-reset@example.com")).isEmpty();
    }

    @Test
    void 링크는_한_번만_쓸_수_있다() throws Exception {
        requestReset(user.email());
        String token = sentToken(user.email());
        confirm(token, NEW_PASSWORD).andExpect(status().isOk());

        confirm(token, "another789")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("PASSWORD_RESET_TOKEN_INVALID"));
    }

    @Test
    void 링크는_30분이_지나면_만료된다() throws Exception {
        requestReset(user.email());
        String token = sentToken(user.email());

        clock.advance(Duration.ofMinutes(30).plusSeconds(1));

        confirm(token, NEW_PASSWORD)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("PASSWORD_RESET_TOKEN_INVALID"));
    }

    @Test
    void 같은_계정으로_연달아_요청하면_발송_간격_동안은_다시_보내지_않는다() throws Exception {
        requestReset(user.email()).andExpect(status().isOk());
        requestReset(user.email()).andExpect(status().isOk());
        assertThat(sentTo(user.email())).hasSize(1);

        clock.advance(Duration.ofSeconds(61));
        requestReset(user.email()).andExpect(status().isOk());
        assertThat(sentTo(user.email())).hasSize(2);
    }

    @Test
    void 한_시간에_5번을_넘게_보내지_않는다() throws Exception {
        for (int i = 0; i < 7; i++) {
            requestReset(user.email()).andExpect(status().isOk());
            clock.advance(Duration.ofSeconds(61));
        }
        assertThat(sentTo(user.email())).hasSize(5);
    }

    @Test
    void 새_링크를_쓰면_먼저_받은_링크도_더는_쓸_수_없다() throws Exception {
        requestReset(user.email());
        String first = sentToken(user.email());
        clock.advance(Duration.ofSeconds(61));
        requestReset(user.email());
        String second = sentTo(user.email()).get(1).rawToken();

        confirm(second, NEW_PASSWORD).andExpect(status().isOk());

        confirm(first, "another789").andExpect(status().isBadRequest());
    }

    @Test
    void 재설정하면_모든_기기의_로그인이_끊긴다() throws Exception {
        Cookie refresh = login(user.email(), TestApi.PASSWORD, "10.9.0.2").andReturn().getResponse().getCookie("sl_refresh");
        requestReset(user.email());

        confirm(sentToken(user.email()), NEW_PASSWORD).andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/auth/refresh").cookie(refresh))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void 재설정하면_로그인_잠금이_풀린다() throws Exception {
        for (int ip = 1; ip <= 5; ip++) {
            for (int i = 0; i < 4; i++) {
                login(user.email(), "wrongpass1", "10.8.0." + ip);
            }
        }
        login(user.email(), TestApi.PASSWORD, "10.8.0.99").andExpect(status().isTooManyRequests());

        requestReset(user.email());
        confirm(sentToken(user.email()), NEW_PASSWORD).andExpect(status().isOk());

        login(user.email(), NEW_PASSWORD, "10.8.0.99").andExpect(status().isOk());
    }

    @Test
    void 새_비밀번호도_비밀번호_규칙을_지켜야_한다() throws Exception {
        requestReset(user.email());

        confirm(sentToken(user.email()), "short")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"));
    }

    @Test
    void 가입하려면_약관_동의가_필요하고_동의한_버전이_저장된다() throws Exception {
        mockMvc.perform(post("/api/v1/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("email", "noagree@example.com", "password", TestApi.PASSWORD, "nickname", "미동의", "atLeast14", true))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.fieldErrors[0].field").value("agreedToTerms"));

        assertThat(userRepository.findById(user.id()).orElseThrow().getTermsVersion()).isEqualTo(LegalTerms.CURRENT_VERSION);
        assertThat(userRepository.findById(user.id()).orElseThrow().getTermsAgreedAt()).isNotNull();
    }

    // ------------------------------------------------------------------ helpers

    private ResultActions requestReset(String email) throws Exception {
        return mockMvc.perform(post("/api/v1/auth/password-reset/request")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("email", email))));
    }

    private ResultActions confirm(String token, String newPassword) throws Exception {
        return mockMvc.perform(post("/api/v1/auth/password-reset/confirm")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("token", token, "newPassword", newPassword))));
    }

    private ResultActions login(String email, String password, String ip) throws Exception {
        return mockMvc.perform(post("/api/v1/auth/login")
                .with(request -> { request.setRemoteAddr(ip); return request; })
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("email", email, "password", password))));
    }

    private List<PasswordResetRequested> sentTo(String email) {
        return events.stream(PasswordResetRequested.class).filter(e -> e.email().equals(email)).toList();
    }

    private String sentToken(String email) {
        List<PasswordResetRequested> sent = sentTo(email);
        assertThat(sent).as("재설정 메일 발송").isNotEmpty();
        return sent.getLast().rawToken();
    }

    private String json(Object body) throws Exception {
        return objectMapper.writeValueAsString(body);
    }
}
