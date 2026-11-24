package com.sharedledger.domain.settlement;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sharedledger.support.IntegrationTest;
import com.sharedledger.support.TestApi;
import com.sharedledger.support.TestApi.TestUser;

/**
 * 예산·정산 통합 테스트.
 * 공유 가계부(A=ADMIN, B=MEMBER), 11월:
 *  A 결제 30,000 (식비, 1/N) / B 결제 10,000 (1/N) / B PRIVATE 5,000 / A 수입 50,000
 *  → 정산 대상 = 공유 지출 40,000. A 잔액 +10,000, B −10,000 → B 가 A 에게 10,000
 */
@IntegrationTest
class BudgetAndSettlementIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;

    private TestApi api;
    private TestUser a;
    private TestUser b;
    private Long bookId;
    private Long food;
    private Long aTx;
    private String base;

    @BeforeEach
    void setUp() throws Exception {
        api = new TestApi(mockMvc, objectMapper);
        a = api.signup("A");
        b = api.signup("B");
        bookId = api.createSharedBook(a, "정산 테스트");
        api.join(b, api.createCodeInvitation(a, bookId, null));
        base = "/api/v1/books/" + bookId;
        food = TestApi.longValue(api.get(a, base + "/categories?type=EXPENSE").andReturn(), "$.data[0].id");

        aTx = create(a, tx("EXPENSE", 30_000, Map.of("categoryId", food)));
        create(b, tx("EXPENSE", 10_000, Map.of()));
        create(b, tx("EXPENSE", 5_000, Map.of("visibility", "PRIVATE", "categoryId", food)));
        create(a, tx("INCOME", 50_000, Map.of()));
    }

    @Nested
    @DisplayName("예산")
    class Budgets {

        @Test
        void 사용액은_공유_지출만_계산하고_초과_여부를_알려준다() throws Exception {
            // 카테고리 예산 합계는 월 전체 예산을 넘을 수 없다 (D-45)
            api.put(a, base + "/budgets", Map.of("month", "2026-11", "total", 35_000,
                            "categories", List.of(Map.of("categoryId", food, "amount", 35_000))))
                    .andExpect(status().isOk());

            api.get(b, base + "/budgets?month=2026-11")
                    .andExpect(jsonPath("$.data.totalSpent").value(40000))
                    .andExpect(jsonPath("$.data.total.amount").value(35000))
                    .andExpect(jsonPath("$.data.total.remaining").value(-5000))
                    .andExpect(jsonPath("$.data.total.usageRate").value(114.3))
                    .andExpect(jsonPath("$.data.total.exceeded").value(true))
                    .andExpect(jsonPath("$.data.categories[0].spent").value(30000))   // B 의 PRIVATE 5,000 제외
                    .andExpect(jsonPath("$.data.categories[0].exceeded").value(false));
        }

        @Test
        void 일반_구성원은_예산을_설정할_수_없다() throws Exception {
            api.put(b, base + "/budgets", Map.of("month", "2026-11", "total", 1_000)).andExpect(status().isForbidden());
        }

        @Test
        void 저장하지_않은_카테고리_예산은_삭제되고_전월_예산을_복사할_수_있다() throws Exception {
            api.put(a, base + "/budgets", Map.of("month", "2026-11", "total", 100_000,
                    "categories", List.of(Map.of("categoryId", food, "amount", 30_000))));
            api.put(a, base + "/budgets", Map.of("month", "2026-11", "total", 90_000, "categories", List.of()))
                    .andExpect(jsonPath("$.data.categories", hasSize(0)))
                    .andExpect(jsonPath("$.data.total.amount").value(90000));

            api.post(a, base + "/budgets/copy?from=2026-11&to=2026-12", null)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.month").value("2026-12"))
                    .andExpect(jsonPath("$.data.total.amount").value(90000));
            api.post(a, base + "/budgets/copy?from=2026-11&to=2026-12", null)
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.error.code").value("BUDGET_ALREADY_EXISTS"));
        }

        @Test
        void 개인_가계부_예산은_본인이_설정한다() throws Exception {
            api.put(a, "/api/v1/books/{id}/budgets", Map.of("month", "2026-11", "total", 500_000), a.personalBookId())
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.total.spent").value(0));
        }
    }

    @Nested
    @DisplayName("정산")
    class Settlements {

        @Test
        void 미리보기는_공유_지출만_대상으로_송금을_계산한다() throws Exception {
            api.get(b, base + "/settlements/preview?from=2026-11-01&to=2026-11-30")
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.totalAmount").value(40000))
                    .andExpect(jsonPath("$.data.transactionCount").value(2))
                    .andExpect(jsonPath("$.data.members[?(@.userId == " + a.id() + ")].balance").value(contains(10000)))
                    .andExpect(jsonPath("$.data.members[?(@.userId == " + b.id() + ")].balance").value(contains(-10000)))
                    .andExpect(jsonPath("$.data.transfers", hasSize(1)))
                    .andExpect(jsonPath("$.data.transfers[0].fromNickname").value("B"))
                    .andExpect(jsonPath("$.data.transfers[0].toNickname").value("A"))
                    .andExpect(jsonPath("$.data.transfers[0].amount").value(10000));
        }

        @Test
        void 정산을_요청하면_대상_거래가_잠기고_같은_거래는_다시_정산되지_않는다() throws Exception {
            MvcResult created = requestSettlement(a).andExpect(status().isCreated())
                    .andExpect(jsonPath("$.data.status").value("REQUESTED"))
                    .andExpect(jsonPath("$.data.transactions", hasSize(2)))
                    .andReturn();

            api.get(a, base + "/transactions/{id}", aTx).andExpect(jsonPath("$.data.locked").value(true));
            api.put(a, base + "/transactions/{id}", withVersion(tx("EXPENSE", 1, Map.of()), 1), aTx)
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.error.code").value("TRANSACTION_LOCKED_BY_SETTLEMENT"));
            requestSettlement(b).andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("NOTHING_TO_SETTLE"));

            api.get(b, base + "/settlements")
                    .andExpect(jsonPath("$.data.content", hasSize(1)))
                    .andExpect(jsonPath("$.data.content[0].id").value(TestApi.longValue(created, "$.data.id")));
        }

        @Test
        void 완료는_요청자나_관리자만_할_수_있고_한_번만_가능하다() throws Exception {
            Long id = TestApi.longValue(requestSettlement(a).andReturn(), "$.data.id");

            api.get(b, base + "/settlements/{id}", id).andExpect(jsonPath("$.data.canManage").value(false));
            api.post(b, base + "/settlements/{id}/complete", null, id).andExpect(status().isForbidden());

            api.post(a, base + "/settlements/{id}/complete", null, id)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.status").value("COMPLETED"))
                    .andExpect(jsonPath("$.data.completedAt").isString());
            api.post(a, base + "/settlements/{id}/complete", null, id)
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.error.code").value("INVALID_SETTLEMENT_STATUS"));
            api.get(a, base + "/transactions/{id}", aTx).andExpect(jsonPath("$.data.locked").value(true));
        }

        @Test
        void 취소하면_거래_잠금이_풀리고_기록은_보존되며_다시_정산할_수_있다() throws Exception {
            Long id = TestApi.longValue(requestSettlement(a).andReturn(), "$.data.id");
            api.post(a, base + "/settlements/{id}/complete", null, id);

            api.post(a, base + "/settlements/{id}/cancel", Map.of("reason", "금액 정정"), id)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.status").value("CANCELED"))
                    .andExpect(jsonPath("$.data.cancelReason").value("금액 정정"));

            // 잠금 해제 → 수정 가능. 원래 정산서는 정산 시점 금액(30,000)을 그대로 보여준다 (원본 6-6)
            long version = TestApi.longValue(api.get(a, base + "/transactions/{id}", aTx).andReturn(), "$.data.version");
            api.put(a, base + "/transactions/{id}", withVersion(tx("EXPENSE", 40_000, Map.of()), version), aTx)
                    .andExpect(status().isOk());
            api.get(b, base + "/settlements/{id}", id)
                    .andExpect(jsonPath("$.data.transactions[?(@.transactionId == " + aTx + ")].amount").value(contains(30000)))
                    .andExpect(jsonPath("$.data.transfers[0].amount").value(10000));

            // 재계산: 새 정산에 이전 정산 연결 (이력 보존, D-06)
            api.post(a, base + "/settlements", Map.of("from", "2026-11-01", "to", "2026-11-30", "previousSettlementId", id))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.data.previousSettlementId").value(id))
                    .andExpect(jsonPath("$.data.totalAmount").value(50000))
                    .andExpect(jsonPath("$.data.transfers[0].amount").value(15000));
            api.post(a, base + "/settlements/{id}/cancel", null, id)
                    .andExpect(jsonPath("$.error.code").value("INVALID_SETTLEMENT_STATUS"));
        }

        @Test
        void 취소_뒤_나만_보기로_바꾸거나_삭제한_거래는_정산_상세에서_제목을_가린다() throws Exception {
            Long id = TestApi.longValue(requestSettlement(a).andReturn(), "$.data.id");
            api.post(a, base + "/settlements/{id}/cancel", null, id).andExpect(status().isOk());
            String line = "$.data.transactions[?(@.transactionId == " + aTx + ")]";

            long version = TestApi.longValue(api.get(a, base + "/transactions/{id}", aTx).andReturn(), "$.data.version");
            api.put(a, base + "/transactions/{id}", withVersion(tx("EXPENSE", 30_000, Map.of("visibility", "PRIVATE", "categoryId", food)), version), aTx)
                    .andExpect(status().isOk());

            // 다른 구성원: 제목·카테고리를 가리고 금액·부담액(정산 기록)은 그대로
            api.get(b, base + "/settlements/{id}", id)
                    .andExpect(jsonPath(line + ".hidden").value(contains(true)))
                    .andExpect(jsonPath(line + ".title").value(contains(nullValue())))
                    .andExpect(jsonPath(line + ".categoryName").value(contains(nullValue())))
                    .andExpect(jsonPath(line + ".amount").value(contains(30000)))
                    .andExpect(jsonPath("$.data.transfers[0].amount").value(10000));
            // 작성자 본인은 볼 수 있는 거래라 그대로
            api.get(a, base + "/settlements/{id}", id)
                    .andExpect(jsonPath(line + ".hidden").value(contains(false)))
                    .andExpect(jsonPath(line + ".title").value(contains("EXPENSE-30000")));

            // 삭제하면 작성자에게도 가린다
            api.delete(a, base + "/transactions/{id}", aTx).andExpect(status().isOk());
            api.get(a, base + "/settlements/{id}", id)
                    .andExpect(jsonPath(line + ".hidden").value(contains(true)))
                    .andExpect(jsonPath(line + ".title").value(contains(nullValue())));
        }

        @Test
        void 개인_가계부와_비구성원은_정산할_수_없다() throws Exception {
            api.get(a, "/api/v1/books/{id}/settlements/preview?from=2026-11-01&to=2026-11-30", a.personalBookId())
                    .andExpect(jsonPath("$.error.code").value("PERSONAL_BOOK_RESTRICTED"));
            TestUser outsider = api.signup("Outsider");
            api.get(outsider, base + "/settlements").andExpect(status().isNotFound());
        }
    }

    private org.springframework.test.web.servlet.ResultActions requestSettlement(TestUser user) throws Exception {
        return api.post(user, base + "/settlements", Map.of("from", "2026-11-01", "to", "2026-11-30"));
    }

    private Long create(TestUser user, Map<String, Object> body) throws Exception {
        return TestApi.longValue(api.post(user, base + "/transactions", body).andExpect(status().isCreated()).andReturn(), "$.data.id");
    }

    private static Map<String, Object> tx(String type, long amount, Map<String, Object> extra) {
        Map<String, Object> body = new HashMap<>(Map.of("type", type, "title", type + "-" + amount, "amount", amount,
                "transactionDate", "2026-11-10"));
        body.putAll(extra);
        return body;
    }

    private static Map<String, Object> withVersion(Map<String, Object> body, long version) {
        Map<String, Object> copy = new HashMap<>(body);
        copy.put("version", version);
        return copy;
    }
}
