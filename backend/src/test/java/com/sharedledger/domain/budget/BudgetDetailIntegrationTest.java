package com.sharedledger.domain.budget;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.HashMap;
import java.util.List;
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
 * 상세 예산 (D-41): 매달 이어지는 예산, 이 달부터 예산 없음·이전 예산 따르기, 구성원별 예산(부담액 기준),
 * 세부 항목별 사용액. 공유 가계부 A = 관리자, B = 구성원. 11월:
 *  A 결제 30,000 식비 1/N (A 15,000 · B 15,000) / B 결제 10,000 B 혼자 부담 / B 나만 보기 5,000 식비
 *  → 공유 지출 40,000, 부담액 A 15,000 · B 25,000
 */
@IntegrationTest
class BudgetDetailIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;

    private TestApi api;
    private TestUser a;
    private TestUser b;
    private Long bookId;
    private String budgets;
    private Long food;

    @BeforeEach
    void setUp() throws Exception {
        api = new TestApi(mockMvc, objectMapper);
        a = api.signup("A");
        b = api.signup("B");
        bookId = api.createSharedBook(a, "생활비");
        api.join(b, api.createCodeInvitation(a, bookId, null));
        budgets = "/api/v1/books/" + bookId + "/budgets";
        food = systemId("식비");

        create(a, tx(30_000, Map.of("categoryId", food)));
        create(b, tx(10_000, Map.of("shares", List.of(Map.of("userId", b.id())))));
        create(b, tx(5_000, Map.of("visibility", "PRIVATE", "categoryId", food)));
    }

    @Test
    void 예산은_다음에_직접_정한_달_전까지_이어진다() throws Exception {
        api.put(a, budgets, Map.of("month", "2026-09", "total", 100_000,
                "categories", List.of(Map.of("categoryId", food, "amount", 30_000)))).andExpect(status().isOk());

        api.get(b, budgets + "?month=2026-11")
                .andExpect(jsonPath("$.data.month").value("2026-11"))
                .andExpect(jsonPath("$.data.sourceMonth").value("2026-09"))
                .andExpect(jsonPath("$.data.inherited").value(true))
                .andExpect(jsonPath("$.data.total.amount").value(100000))
                .andExpect(jsonPath("$.data.total.spent").value(40000))            // 사용액은 그 달(11월) 기준
                .andExpect(jsonPath("$.data.categories[0].spent").value(30000))   // 나만 보기 5,000 제외
                .andExpect(jsonPath("$.data.categories[0].exceeded").value(false));
        api.get(b, budgets + "?month=2026-08")
                .andExpect(jsonPath("$.data.sourceMonth").value(nullValue()))
                .andExpect(jsonPath("$.data.total").value(nullValue()))
                .andExpect(jsonPath("$.data.categories", empty()));

        // 11월에 바꾸면 11월부터 새 예산, 10월은 그대로 9월 예산
        api.put(a, budgets, Map.of("month", "2026-11", "total", 120_000, "categories", List.of()))
                .andExpect(jsonPath("$.data.sourceMonth").value("2026-11"))
                .andExpect(jsonPath("$.data.inherited").value(false));
        api.get(a, budgets + "?month=2027-02")
                .andExpect(jsonPath("$.data.sourceMonth").value("2026-11"))
                .andExpect(jsonPath("$.data.total.amount").value(120000))
                .andExpect(jsonPath("$.data.categories", empty()));
        api.get(a, budgets + "?month=2026-10")
                .andExpect(jsonPath("$.data.sourceMonth").value("2026-09"))
                .andExpect(jsonPath("$.data.total.amount").value(100000));
    }

    @Test
    void 이번_달부터_예산_없음과_이전_예산_따르기() throws Exception {
        api.put(a, budgets, Map.of("month", "2026-10", "total", 100_000)).andExpect(status().isOk());
        // 모두 비워 저장 = 이 달부터 예산 없음
        api.put(a, budgets, Map.of("month", "2026-11", "categories", List.of(), "members", List.of())).andExpect(status().isOk());
        api.get(b, budgets + "?month=2026-12")
                .andExpect(jsonPath("$.data.sourceMonth").value("2026-11"))
                .andExpect(jsonPath("$.data.inherited").value(true))
                .andExpect(jsonPath("$.data.total").value(nullValue()))
                .andExpect(jsonPath("$.data.totalSpent").value(0));

        // 이미 직접 정한 달로는 복사할 수 없다
        api.post(a, budgets + "/copy?from=2026-10&to=2026-11", null).andExpect(status().isConflict());

        api.delete(b, budgets + "?month=2026-11").andExpect(status().isForbidden());
        api.delete(a, budgets + "?month=2026-11")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.sourceMonth").value("2026-10"))
                .andExpect(jsonPath("$.data.inherited").value(true))
                .andExpect(jsonPath("$.data.total.amount").value(100000));
        api.get(b, budgets + "?month=2026-12").andExpect(jsonPath("$.data.total.amount").value(100000));

        // 정한 달이 하나도 없으면 예산 없음
        api.delete(a, budgets + "?month=2026-10").andExpect(jsonPath("$.data.sourceMonth").value(nullValue()));
    }

    @Test
    void 구성원별_예산은_부담액_기준이고_나만_보기_거래는_세지_않는다() throws Exception {
        api.put(a, budgets, Map.of("month", "2026-11", "members", List.of(
                        Map.of("userId", b.id(), "amount", 20_000), Map.of("userId", a.id(), "amount", 20_000))))
                .andExpect(status().isOk());

        api.get(b, budgets + "?month=2026-11")
                .andExpect(jsonPath("$.data.total").value(nullValue()))
                .andExpect(jsonPath("$.data.members", hasSize(2)))
                .andExpect(jsonPath("$.data.members[*].memberName").value(contains("A", "B")))
                .andExpect(jsonPath("$.data.members[0].memberId").value(a.id()))
                .andExpect(jsonPath("$.data.members[0].spent").value(15000))
                .andExpect(jsonPath("$.data.members[0].exceeded").value(false))
                .andExpect(jsonPath("$.data.members[1].spent").value(25000))      // 나만 보기 5,000 제외
                .andExpect(jsonPath("$.data.members[1].remaining").value(-5000))
                .andExpect(jsonPath("$.data.members[1].exceeded").value(true));
        // 다음 달로 이어진다
        api.get(b, budgets + "?month=2026-12")
                .andExpect(jsonPath("$.data.members[*].amount").value(contains(20000, 20000)))
                .andExpect(jsonPath("$.data.members[*].spent").value(contains(0, 0)));

        // 구성원이 아닌 사람, 개인 가계부, 관리자 아닌 사람
        TestUser outsider = api.signup("C");
        api.put(a, budgets, Map.of("month", "2026-11", "members", List.of(Map.of("userId", outsider.id(), "amount", 1_000))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_REQUEST"));
        api.put(a, "/api/v1/books/" + a.personalBookId() + "/budgets",
                        Map.of("month", "2026-11", "members", List.of(Map.of("userId", a.id(), "amount", 1_000))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("PERSONAL_BOOK_RESTRICTED"));
        api.put(b, budgets, Map.of("month", "2026-11", "members", List.of(Map.of("userId", b.id(), "amount", 99_000))))
                .andExpect(status().isForbidden());

        // 저장할 때 빠진 구성원 예산은 지워진다
        api.put(a, budgets, Map.of("month", "2026-11", "total", 50_000, "members", List.of(Map.of("userId", a.id(), "amount", 30_000))))
                .andExpect(jsonPath("$.data.members[*].memberName").value(contains("A")))
                .andExpect(jsonPath("$.data.total.amount").value(50000));
    }

    @Test
    void 최상위_카테고리_예산은_세부_항목별_사용액을_함께_준다() throws Exception {
        Long eatOut = TestApi.longValue(api.post(a, "/api/v1/books/" + bookId + "/categories",
                Map.of("type", "EXPENSE", "name", "외식", "parentId", food)).andExpect(status().isCreated()).andReturn(), "$.data.id");
        Long transit = systemId("교통");
        create(a, tx(20_000, Map.of("categoryId", eatOut)));
        create(a, tx(3_000, Map.of("categoryId", transit)));

        api.put(a, budgets, Map.of("month", "2026-11", "categories", List.of(
                Map.of("categoryId", food, "amount", 100_000),
                Map.of("categoryId", eatOut, "amount", 10_000),
                Map.of("categoryId", transit, "amount", 5_000)))).andExpect(status().isOk());

        api.get(b, budgets + "?month=2026-11")
                .andExpect(jsonPath("$.data.categories[*].categoryName").value(contains("식비", "식비 › 외식", "교통")))
                .andExpect(jsonPath("$.data.categories[0].spent").value(50000))
                .andExpect(jsonPath("$.data.categories[0].breakdown[*].name").value(contains("세부 미지정", "외식")))
                .andExpect(jsonPath("$.data.categories[0].breakdown[*].spent").value(contains(30000, 20000)))
                .andExpect(jsonPath("$.data.categories[0].breakdown[0].categoryId").value(food))
                .andExpect(jsonPath("$.data.categories[0].parentId").value(nullValue()))
                .andExpect(jsonPath("$.data.categories[1].parentId").value(food))
                .andExpect(jsonPath("$.data.categories[1].spent").value(20000))
                .andExpect(jsonPath("$.data.categories[1].exceeded").value(true))
                .andExpect(jsonPath("$.data.categories[1].breakdown", empty()))
                .andExpect(jsonPath("$.data.categories[2].breakdown", empty()));
    }

    @Test
    void 상위_예산은_세부_합계_이상이고_비우면_합계로_채운다() throws Exception {
        // D-45: 상위 = 세부 합계 + 여유분, 월 전체 = 최상위 카테고리 합계 + 여유분
        String cats = "/api/v1/books/" + bookId + "/categories";
        Long eatOut = TestApi.longValue(api.post(a, cats, Map.of("type", "EXPENSE", "name", "외식", "parentId", food))
                .andExpect(status().isCreated()).andReturn(), "$.data.id");
        Long delivery = TestApi.longValue(api.post(a, cats, Map.of("type", "EXPENSE", "name", "배달", "parentId", food))
                .andExpect(status().isCreated()).andReturn(), "$.data.id");
        Long transit = systemId("교통");

        // 상위·전체를 비우면 합계로
        api.put(a, budgets, Map.of("month", "2026-11", "categories", List.of(
                        Map.of("categoryId", eatOut, "amount", 30_000), Map.of("categoryId", delivery, "amount", 20_000),
                        Map.of("categoryId", transit, "amount", 10_000))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.categories[*].categoryName").value(containsInAnyOrder("식비", "식비 › 외식", "식비 › 배달", "교통")))
                .andExpect(jsonPath("$.data.categories[0].categoryName").value("식비"))
                .andExpect(jsonPath("$.data.categories[0].amount").value(50000))
                .andExpect(jsonPath("$.data.total.amount").value(60000));

        // 상위를 더 크게 = 여유분은 세부 미지정 몫
        api.put(a, budgets, Map.of("month", "2026-11", "total", 200_000, "categories", List.of(
                        Map.of("categoryId", food, "amount", 80_000), Map.of("categoryId", eatOut, "amount", 30_000))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.categories[0].amount").value(80000))
                .andExpect(jsonPath("$.data.total.amount").value(200000));

        // 세부 합계가 상위보다 크거나, 카테고리 합계가 월 전체보다 크면 저장하지 않는다
        api.put(a, budgets, Map.of("month", "2026-11", "categories", List.of(
                        Map.of("categoryId", food, "amount", 40_000),
                        Map.of("categoryId", eatOut, "amount", 30_000), Map.of("categoryId", delivery, "amount", 20_000))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_REQUEST"));
        api.put(a, budgets, Map.of("month", "2026-11", "total", 50_000, "categories", List.of(
                        Map.of("categoryId", eatOut, "amount", 30_000), Map.of("categoryId", transit, "amount", 30_000))))
                .andExpect(status().isBadRequest());
        // 거절된 요청은 아무것도 바꾸지 않는다
        api.get(b, budgets + "?month=2026-11")
                .andExpect(jsonPath("$.data.total.amount").value(200000))
                .andExpect(jsonPath("$.data.categories[0].amount").value(80000));
    }

    // ------------------------------------------------------------------ helpers

    private Long systemId(String name) throws Exception {
        List<Integer> ids = TestApi.read(api.get(a, "/api/v1/books/" + bookId + "/categories?type=EXPENSE").andReturn(),
                "$.data[?(@.name == '" + name + "' && @.system == true)].id");
        return ids.get(0).longValue();
    }

    private void create(TestUser user, Map<String, Object> body) throws Exception {
        api.post(user, "/api/v1/books/" + bookId + "/transactions", body).andExpect(status().isCreated());
    }

    private static Map<String, Object> tx(long amount, Map<String, Object> extra) {
        Map<String, Object> body = new HashMap<>(Map.of("type", "EXPENSE", "title", "t-" + amount, "amount", amount,
                "transactionDate", "2026-11-10"));
        body.putAll(extra);
        return body;
    }
}
