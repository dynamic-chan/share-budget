package com.sharedledger.domain.statistics;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sharedledger.support.IntegrationTest;
import com.sharedledger.support.TestApi;
import com.sharedledger.support.TestApi.TestUser;

/**
 * 통계·대시보드. 핵심: 공유 가계부 통계는 BOOK 거래만 (D-03) — 작성자 본인이 봐도 PRIVATE 는 빠진다.
 * 대시보드는 개인·공유를 분리하고 합산 잔액을 만들지 않는다 (D-18).
 *
 * 시나리오(공유 가계부, A=관리자, B=구성원)
 *  11월: A 결제 10,000(1/N), B 결제 6,000(1/N), B PRIVATE 50,000, A 받은 수입 3,000
 *  10월: A 결제 8,000(1/N)
 *  A 개인 가계부 11월: 수입 2,000,000, 지출 식비 30,000
 */
@IntegrationTest
class StatisticsAndDashboardIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;

    private TestApi api;
    private TestUser a;
    private TestUser b;
    private Long bookId;
    private String stats;

    @BeforeEach
    void setUp() throws Exception {
        api = new TestApi(mockMvc, objectMapper);
        a = api.signup("A");
        b = api.signup("B");
        bookId = api.createSharedBook(a, "생활비");
        api.join(b, api.createCodeInvitation(a, bookId, null));
        stats = "/api/v1/books/" + bookId + "/stats";

        String tx = "/api/v1/books/" + bookId + "/transactions";
        Long food = TestApi.longValue(api.get(a, "/api/v1/books/{id}/categories?type=EXPENSE", bookId).andReturn(), "$.data[0].id");
        post(a, tx, tx("EXPENSE", 10_000, "2026-11-03", Map.of("categoryId", food)));
        post(b, tx, tx("EXPENSE", 6_000, "2026-11-05", Map.of()));
        post(b, tx, tx("EXPENSE", 50_000, "2026-11-05", Map.of("visibility", "PRIVATE")));
        post(a, tx, tx("INCOME", 3_000, "2026-11-07", Map.of()));
        post(a, tx, tx("EXPENSE", 8_000, "2026-10-20", Map.of()));

        String personal = "/api/v1/books/" + a.personalBookId() + "/transactions";
        post(a, personal, tx("INCOME", 2_000_000, "2026-11-01", Map.of()));
        post(a, personal, tx("EXPENSE", 30_000, "2026-11-02", Map.of("categoryId", food)));
    }

    @Test
    void 월별_통계는_공유_거래만_집계하고_전월_대비를_계산한다() throws Exception {
        for (TestUser viewer : new TestUser[] {a, b}) {   // 보는 사람과 무관하게 같은 값
            api.get(viewer, stats + "/monthly?month=2026-11")
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.current.expense").value(16000))
                    .andExpect(jsonPath("$.data.current.income").value(3000))
                    .andExpect(jsonPath("$.data.current.net").value(-13000))
                    .andExpect(jsonPath("$.data.previous.expense").value(8000))
                    .andExpect(jsonPath("$.data.expenseDiff").value(8000))
                    .andExpect(jsonPath("$.data.expenseRate").value(100))
                    .andExpect(jsonPath("$.data.incomeRate").doesNotExist());
        }
    }

    @Test
    void 카테고리별_통계는_비율과_미분류를_포함한다() throws Exception {
        api.get(b, stats + "/categories?month=2026-11&type=EXPENSE")
                .andExpect(jsonPath("$.data.total").value(16000))
                .andExpect(jsonPath("$.data.categories", hasSize(2)))
                .andExpect(jsonPath("$.data.categories[0].amount").value(10000))
                .andExpect(jsonPath("$.data.categories[0].ratio").value(62.5))
                .andExpect(jsonPath("$.data.categories[1].name").value("미분류"))
                .andExpect(jsonPath("$.data.categories[1].amount").value(6000));
    }

    @Test
    void 구성원별_결제액과_부담액() throws Exception {
        api.get(a, stats + "/members?month=2026-11")
                .andExpect(jsonPath("$.data.members", hasSize(2)))
                .andExpect(jsonPath("$.data.members[?(@.userId == " + a.id() + ")].paid").value(contains(10000)))
                .andExpect(jsonPath("$.data.members[?(@.userId == " + a.id() + ")].burden").value(contains(8000)))
                .andExpect(jsonPath("$.data.members[?(@.userId == " + a.id() + ")].balance").value(contains(2000)))
                .andExpect(jsonPath("$.data.members[?(@.userId == " + b.id() + ")].balance").value(contains(-2000)));
    }

    @Test
    void 연간_추이() throws Exception {
        api.get(a, stats + "/yearly?year=2026")
                .andExpect(jsonPath("$.data.months", hasSize(12)))
                .andExpect(jsonPath("$.data.months[9].expense").value(8000))
                .andExpect(jsonPath("$.data.months[10].expense").value(16000))
                .andExpect(jsonPath("$.data.total.expense").value(24000));
    }

    @Test
    void 내_나만_보기_포함은_요청자_본인의_PRIVATE_만_더한다() throws Exception {
        // B 가 켜면 B 의 PRIVATE 50,000 이 더해지고, A 가 켜도 B 의 PRIVATE 는 들어가지 않는다 (D-42, 핵심 정책 4)
        api.get(b, stats + "/monthly?month=2026-11&includeMyPrivate=true")
                .andExpect(jsonPath("$.data.current.expense").value(66000))
                .andExpect(jsonPath("$.data.previous.expense").value(8000));
        api.get(a, stats + "/monthly?month=2026-11&includeMyPrivate=true")
                .andExpect(jsonPath("$.data.current.expense").value(16000));
        api.get(b, stats + "/categories?month=2026-11&type=EXPENSE&includeMyPrivate=true")
                .andExpect(jsonPath("$.data.total").value(66000))
                .andExpect(jsonPath("$.data.categories[0].name").value("미분류"))
                .andExpect(jsonPath("$.data.categories[0].amount").value(56000));
        api.get(a, stats + "/categories?month=2026-11&type=EXPENSE&includeMyPrivate=true")
                .andExpect(jsonPath("$.data.total").value(16000));
        api.get(b, stats + "/yearly?year=2026&includeMyPrivate=true")
                .andExpect(jsonPath("$.data.months[10].expense").value(66000))
                .andExpect(jsonPath("$.data.total.expense").value(74000));
        api.get(a, stats + "/yearly?year=2026&includeMyPrivate=true")
                .andExpect(jsonPath("$.data.total.expense").value(24000));
        // 구성원별은 스위치와 무관하게 공유 거래만
        api.get(b, stats + "/members?month=2026-11&includeMyPrivate=true")
                .andExpect(jsonPath("$.data.members[?(@.userId == " + b.id() + ")].paid").value(contains(6000)));
    }

    @Test
    void 거래_목록_조건의_합계는_보이는_거래만_센다() throws Exception {
        String totals = "/api/v1/books/" + bookId + "/transactions/totals?from=2026-11-01&to=2026-11-30";
        Long food = TestApi.longValue(api.get(a, "/api/v1/books/{id}/categories?type=EXPENSE", bookId).andReturn(), "$.data[0].id");
        api.get(a, totals + "&type=EXPENSE")
                .andExpect(jsonPath("$.data.count").value(2))
                .andExpect(jsonPath("$.data.expense").value(16000))
                .andExpect(jsonPath("$.data.income").value(0));
        api.get(b, totals)                                   // B 는 자기 PRIVATE 50,000 도 목록에 보인다
                .andExpect(jsonPath("$.data.count").value(4))
                .andExpect(jsonPath("$.data.expense").value(66000))
                .andExpect(jsonPath("$.data.income").value(3000));
        api.get(b, totals + "&type=EXPENSE&visibility=BOOK")   // 통계와 같은 범위
                .andExpect(jsonPath("$.data.expense").value(16000));
        api.get(b, totals + "&categoryIds=" + food)
                .andExpect(jsonPath("$.data.count").value(1))
                .andExpect(jsonPath("$.data.expense").value(10000));
        api.get(api.signup("Outsider"), totals).andExpect(status().isNotFound());
    }

    @Test
    void 개인_가계부_통계는_본인_거래_전체() throws Exception {
        api.get(a, "/api/v1/books/{id}/stats/monthly?month=2026-11", a.personalBookId())
                .andExpect(jsonPath("$.data.current.income").value(2000000))
                .andExpect(jsonPath("$.data.current.expense").value(30000));
    }

    @Test
    void 비구성원은_통계를_볼_수_없다() throws Exception {
        TestUser outsider = api.signup("Outsider");
        api.get(outsider, stats + "/monthly").andExpect(status().isNotFound());
    }

    @Test
    void 대시보드는_개인과_공유를_분리하고_합산_잔액이_없다() throws Exception {
        api.get(a, "/api/v1/dashboard?month=2026-11")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.personal.bookId").value(a.personalBookId()))
                .andExpect(jsonPath("$.data.personal.income").value(2000000))
                .andExpect(jsonPath("$.data.personal.expense").value(30000))
                .andExpect(jsonPath("$.data.personal.topCategories[0].amount").value(30000))
                .andExpect(jsonPath("$.data.sharedBooks", hasSize(1)))
                .andExpect(jsonPath("$.data.sharedBooks[0].bookId").value(bookId))
                .andExpect(jsonPath("$.data.sharedBooks[0].expense").value(16000))
                .andExpect(jsonPath("$.data.sharedBooks[0].memberCount").value(2))
                .andExpect(jsonPath("$.data.sharedBooks[0].myPaid").value(10000))
                .andExpect(jsonPath("$.data.sharedBooks[0].myPrivateIncome").value(0))
                .andExpect(jsonPath("$.data.sharedBooks[0].myPrivateExpense").value(0))
                .andExpect(jsonPath("$.data.sharedBooks[0].myBurden").value(8000))
                .andExpect(jsonPath("$.data.totalBalance").doesNotExist())
                .andExpect(jsonPath("$.data.total").doesNotExist());
    }

    @Test
    void 최근_거래에_남의_PRIVATE_거래는_없다() throws Exception {
        api.get(a, "/api/v1/dashboard?month=2026-11")
                .andExpect(jsonPath("$.data.recentTransactions[*].amount").value(not(hasItem(50000))));
        api.get(b, "/api/v1/dashboard?month=2026-11")
                .andExpect(jsonPath("$.data.recentTransactions[*].amount").value(hasItem(50000)))
                .andExpect(jsonPath("$.data.sharedBooks[0].myBurden").value(8000));
    }

    @Test
    void 최근_거래는_가계부_유형으로_좁힐_수_있다() throws Exception {
        // 홈은 지금 열린 가계부 유형만 보여 준다 (D-44)
        api.get(a, "/api/v1/dashboard?month=2026-11&bookType=PERSONAL")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.recentTransactions", hasSize(2)))
                .andExpect(jsonPath("$.data.recentTransactions[*].bookId").value(everyItem(is(a.personalBookId().intValue()))));
        api.get(a, "/api/v1/dashboard?month=2026-11&bookType=SHARED")
                .andExpect(jsonPath("$.data.recentTransactions", hasSize(4)))   // B 의 PRIVATE 는 여전히 없다
                .andExpect(jsonPath("$.data.recentTransactions[*].bookId").value(everyItem(is(bookId.intValue()))))
                .andExpect(jsonPath("$.data.recentTransactions[*].amount").value(not(hasItem(50000))));
        api.get(a, "/api/v1/dashboard?month=2026-11")
                .andExpect(jsonPath("$.data.recentTransactions", hasSize(6)));
        // 공유 가계부가 없는 사람
        TestUser solo = api.signup("Solo");
        api.get(solo, "/api/v1/dashboard?bookType=SHARED")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.recentTransactions", hasSize(0)));
        api.get(a, "/api/v1/dashboard?bookType=NOPE").andExpect(status().isBadRequest());
    }

    @Test
    void 공유_카드는_빠진_내_PRIVATE_금액을_본인에게만_따로_알려준다() throws Exception {
        // B 의 PRIVATE 50,000 은 공유 합계(16,000)에 없고, B 에게만 안내용 값으로 내려간다
        api.get(b, "/api/v1/dashboard?month=2026-11")
                .andExpect(jsonPath("$.data.sharedBooks[0].expense").value(16000))
                .andExpect(jsonPath("$.data.sharedBooks[0].myPrivateExpense").value(50000))
                .andExpect(jsonPath("$.data.sharedBooks[0].myPrivateIncome").value(0));
        api.get(a, "/api/v1/dashboard?month=2026-11")
                .andExpect(jsonPath("$.data.sharedBooks[0].myPrivateExpense").value(0));
        // 다른 달은 0
        api.get(b, "/api/v1/dashboard?month=2026-10")
                .andExpect(jsonPath("$.data.sharedBooks[0].myPrivateExpense").value(0));
    }

    private void post(TestUser user, String url, Map<String, Object> body) throws Exception {
        api.post(user, url, body).andExpect(status().isCreated());
    }

    private static Map<String, Object> tx(String type, long amount, String date, Map<String, Object> extra) {
        Map<String, Object> body = new HashMap<>(Map.of("type", type, "title", type + "-" + amount, "amount", amount, "transactionDate", date));
        body.putAll(extra);
        return body;
    }
}
