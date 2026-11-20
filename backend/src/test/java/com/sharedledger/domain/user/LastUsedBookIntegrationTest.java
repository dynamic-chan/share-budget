package com.sharedledger.domain.user;

import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sharedledger.support.IntegrationTest;
import com.sharedledger.support.TestApi;
import com.sharedledger.support.TestApi.TestUser;

/** 로그인했을 때 처음 열 가계부 = 내가 마지막으로 거래를 기록한 가계부 (D-43) */
@IntegrationTest
class LastUsedBookIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;

    private TestApi api;
    private TestUser a;
    private TestUser b;
    private Long shared;

    @BeforeEach
    void setUp() throws Exception {
        api = new TestApi(mockMvc, objectMapper);
        a = api.signup("A");
        b = api.signup("B");
        shared = api.createSharedBook(a, "생활비");
        api.join(b, api.createCodeInvitation(a, shared, null));
    }

    @Test
    void 기록이_없으면_null_이고_마지막으로_기록한_가계부를_준다() throws Exception {
        api.get(b, "/api/v1/users/me").andExpect(jsonPath("$.data.lastUsedBookId").value(nullValue()));

        record(b, b.personalBookId(), "2026-11-10");
        record(b, shared, "2026-10-01");   // 거래 날짜가 아니라 기록한 순서 기준
        api.get(b, "/api/v1/users/me").andExpect(jsonPath("$.data.lastUsedBookId").value(shared));
        // 다시 로그인해도 같은 값
        TestUser again = api.relogin(b);
        api.get(again, "/api/v1/users/me").andExpect(jsonPath("$.data.lastUsedBookId").value(shared));

        record(b, b.personalBookId(), "2026-11-11");
        api.get(b, "/api/v1/users/me").andExpect(jsonPath("$.data.lastUsedBookId").value(b.personalBookId()));
    }

    @Test
    void 남이_기록한_거래와_나간_가계부는_세지_않는다() throws Exception {
        record(b, b.personalBookId(), "2026-11-10");
        record(b, shared, "2026-11-10");
        record(a, shared, "2026-11-11");   // A 의 기록은 B 와 무관
        api.get(b, "/api/v1/users/me").andExpect(jsonPath("$.data.lastUsedBookId").value(shared));
        api.get(a, "/api/v1/users/me").andExpect(jsonPath("$.data.lastUsedBookId").value(shared));

        api.delete(b, "/api/v1/books/" + shared + "/members/me").andExpect(status().isOk());
        api.get(b, "/api/v1/users/me").andExpect(jsonPath("$.data.lastUsedBookId").value(b.personalBookId()));
    }

    private void record(TestUser user, Long bookId, String date) throws Exception {
        api.post(user, "/api/v1/books/" + bookId + "/transactions",
                        Map.of("type", "EXPENSE", "title", "t", "amount", 1_000, "transactionDate", date))
                .andExpect(status().isCreated());
    }
}
