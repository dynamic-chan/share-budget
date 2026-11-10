package com.sharedledger.domain.auth;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sharedledger.support.IntegrationTest;
import com.sharedledger.support.MutableClock;
import com.sharedledger.support.TestApi;
import com.sharedledger.support.TestApi.TestUser;

/**
 * 로그인 무차별 대입 방어 (D-29).
 * 기본값: 같은 IP 에서 한 계정에 5회 실패 → 15분 잠금, 모든 IP 합산 20회 실패 → 15분 잠금.
 */
@IntegrationTest
class LoginLockIntegrationTest {

    private static final String WRONG = "wrong9999";

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private MutableClock clock;

    private TestUser user;

    @BeforeEach
    void setUp() throws Exception {
        user = new TestApi(mockMvc, objectMapper).signup("Lock");
    }

    @AfterEach
    void resetClock() {
        clock.reset();
    }

    @Test
    void 같은_IP에서_5회_실패하면_올바른_비밀번호도_15분간_거부한다() throws Exception {
        for (int i = 0; i < 5; i++) {
            login(user.email(), WRONG, "10.1.0.1").andExpect(status().isUnauthorized());
        }

        login(user.email(), TestApi.PASSWORD, "10.1.0.1")
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.error.code").value("LOGIN_TEMPORARILY_LOCKED"))
                .andExpect(jsonPath("$.error.message").value(containsString("분 후 다시 시도")))
                .andExpect(header().exists(HttpHeaders.RETRY_AFTER));

        clock.advance(Duration.ofMinutes(15).plusSeconds(1));
        login(user.email(), TestApi.PASSWORD, "10.1.0.1").andExpect(status().isOk());
    }

    @Test
    void IP_단위_잠금은_다른_IP의_정상_로그인을_막지_않는다() throws Exception {
        for (int i = 0; i < 5; i++) {
            login(user.email(), WRONG, "10.2.0.1");
        }

        login(user.email(), TestApi.PASSWORD, "10.2.0.2").andExpect(status().isOk());
    }

    @Test
    void 로그인에_성공하면_그_IP의_실패_횟수가_초기화된다() throws Exception {
        for (int i = 0; i < 4; i++) login(user.email(), WRONG, "10.3.0.1");
        login(user.email(), TestApi.PASSWORD, "10.3.0.1").andExpect(status().isOk());

        for (int i = 0; i < 4; i++) login(user.email(), WRONG, "10.3.0.1");
        login(user.email(), TestApi.PASSWORD, "10.3.0.1").andExpect(status().isOk());
    }

    @Test
    void 여러_IP로_나눈_실패도_계정_합산_20회면_모든_IP에서_잠긴다() throws Exception {
        for (int ip = 1; ip <= 5; ip++) {
            for (int i = 0; i < 4; i++) {
                login(user.email(), WRONG, "10.4.0." + ip).andExpect(status().isUnauthorized());
            }
        }

        login(user.email(), TestApi.PASSWORD, "10.4.0.99")
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.error.code").value("LOGIN_TEMPORARILY_LOCKED"));
    }

    @Test
    void 없는_이메일도_똑같이_잠겨_가입_여부를_드러내지_않는다() throws Exception {
        String unknown = "nobody-lock@example.com";
        for (int i = 0; i < 5; i++) {
            login(unknown, WRONG, "10.5.0.1").andExpect(jsonPath("$.error.code").value("INVALID_CREDENTIALS"));
        }

        login(unknown, WRONG, "10.5.0.1").andExpect(jsonPath("$.error.code").value("LOGIN_TEMPORARILY_LOCKED"));
    }

    private ResultActions login(String email, String password, String ip) throws Exception {
        return mockMvc.perform(post("/api/v1/auth/login")
                .with(request -> { request.setRemoteAddr(ip); return request; })
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("email", email, "password", password))));
    }
}
