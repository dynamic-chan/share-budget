package com.sharedledger.domain.transaction;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sharedledger.support.IntegrationTest;
import com.sharedledger.support.TestApi;
import com.sharedledger.support.TestApi.TestUser;

/**
 * 거래 API 통합 테스트. 핵심: PRIVATE 거래는 작성자 외 누구에게도(목록·상세·달력·검색) 보이지 않는다 (원본 6-5).
 * 공유 가계부 구성: admin(ADMIN), member(MEMBER). outsider 는 비구성원.
 */
@IntegrationTest
class TransactionIntegrationTest {

    private static final String DATE = "2026-11-09";

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private JdbcTemplate jdbc;

    private TestApi api;
    private TestUser admin;
    private TestUser member;
    private TestUser outsider;
    private Long bookId;
    private String txUrl;

    @BeforeEach
    void setUp() throws Exception {
        api = new TestApi(mockMvc, objectMapper);
        admin = api.signup("Admin");
        member = api.signup("Member");
        outsider = api.signup("Outsider");
        bookId = api.createSharedBook(admin, "공동생활비");
        api.join(member, api.createCodeInvitation(admin, bookId, null));
        txUrl = "/api/v1/books/" + bookId + "/transactions";
    }

    @Nested
    @DisplayName("PRIVATE 비노출 (원본 6-5)")
    class PrivateVisibility {

        @Test
        void 다른_구성원은_목록_상세_달력_검색_어디서도_PRIVATE_거래를_볼_수_없다() throws Exception {
            Long privateTx = create(member, expense("비밀 선물", 50_000, Map.of("visibility", "PRIVATE")));
            Long sharedTx = create(member, expense("공동 장보기", 30_000, Map.of()));

            // 작성자 본인: 둘 다 보임
            api.get(member, txUrl + "?from=" + DATE + "&to=" + DATE)
                    .andExpect(jsonPath("$.data.content[*].id").value(containsInAnyOrder(privateTx.intValue(), sharedTx.intValue())));
            // 관리자라도 남의 PRIVATE 는 목록·검색·상세·달력 모두 보이지 않음
            api.get(admin, txUrl + "?from=" + DATE + "&to=" + DATE)
                    .andExpect(jsonPath("$.data.content", hasSize(1)))
                    .andExpect(jsonPath("$.data.content[0].id").value(sharedTx));
            api.get(admin, txUrl + "?keyword=비밀&from=" + DATE + "&to=" + DATE)
                    .andExpect(jsonPath("$.data.content", hasSize(0)));
            api.get(admin, txUrl + "?visibility=PRIVATE&from=" + DATE + "&to=" + DATE)
                    .andExpect(jsonPath("$.data.totalElements").value(0));
            api.get(admin, txUrl + "/{id}", privateTx)
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.error.code").value("TRANSACTION_NOT_FOUND"));
            api.get(admin, "/api/v1/books/{id}/calendar?month=2026-11", bookId)
                    .andExpect(jsonPath("$.data.expense").value(30000))
                    .andExpect(jsonPath("$.data.privateExpense").value(0));
            api.get(member, "/api/v1/books/{id}/calendar?month=2026-11", bookId)
                    .andExpect(jsonPath("$.data.expense").value(80000))
                    .andExpect(jsonPath("$.data.privateExpense").value(50000))
                    .andExpect(jsonPath("$.data.privateIncome").value(0));
            // 수정·삭제 시도도 존재를 숨긴다
            api.delete(admin, txUrl + "/{id}", privateTx).andExpect(status().isNotFound());
        }

        @Test
        void 달력의_내_나만_보기_포함을_끄면_공유_거래만_합산하고_켜도_남의_PRIVATE_는_없다() throws Exception {
            create(member, expense("비밀 선물", 50_000, Map.of("visibility", "PRIVATE")));
            create(member, expense("공동 장보기", 30_000, Map.of()));
            String calendar = "/api/v1/books/{id}/calendar?month=2026-11&includeMyPrivate=";

            // 끔: 공유 거래만, 내 나만 보기 금액은 안내용으로 그대로 내려온다
            api.get(member, calendar + "false", bookId)
                    .andExpect(jsonPath("$.data.expense").value(30000))
                    .andExpect(jsonPath("$.data.days[0].expense").value(30000))
                    .andExpect(jsonPath("$.data.privateExpense").value(50000));
            api.get(member, calendar + "true", bookId)
                    .andExpect(jsonPath("$.data.expense").value(80000))
                    .andExpect(jsonPath("$.data.days[0].expense").value(80000));
            // 다른 구성원은 켜도 남의 PRIVATE 가 들어가지 않는다 (핵심 정책 4)
            api.get(admin, calendar + "true", bookId)
                    .andExpect(jsonPath("$.data.expense").value(30000))
                    .andExpect(jsonPath("$.data.privateExpense").value(0));

            // 개인 가계부는 거래가 모두 내 PRIVATE 라 꺼도 전부 보인다
            api.post(member, "/api/v1/books/" + member.personalBookId() + "/transactions", expense("점심", 9_000, Map.of()))
                    .andExpect(status().isCreated());
            api.get(member, "/api/v1/books/{id}/calendar?month=2026-11&includeMyPrivate=false", member.personalBookId())
                    .andExpect(jsonPath("$.data.expense").value(9000))
                    .andExpect(jsonPath("$.data.privateExpense").value(0));
        }

        @Test
        void PRIVATE_거래의_결제자와_부담자는_요청과_무관하게_작성자_본인이다() throws Exception {
            Long id = create(member, expense("개인 지출", 10_000, Map.of("visibility", "PRIVATE",
                    "payerId", admin.id(), "shares", List.of(Map.of("userId", admin.id())))));

            api.get(member, txUrl + "/{id}", id)
                    .andExpect(jsonPath("$.data.payer.userId").value(member.id()))
                    .andExpect(jsonPath("$.data.shares", hasSize(1)))
                    .andExpect(jsonPath("$.data.shares[0].userId").value(member.id()))
                    .andExpect(jsonPath("$.data.shares[0].amount").value(10000));
        }

        @Test
        void 개인_가계부_거래는_항상_PRIVATE이다() throws Exception {
            String personalUrl = "/api/v1/books/" + admin.personalBookId() + "/transactions";
            MvcResult result = api.post(admin, personalUrl, expense("점심", 9_000, Map.of("visibility", "BOOK")))
                    .andExpect(status().isCreated()).andReturn();

            api.get(admin, personalUrl + "/{id}", TestApi.longValue(result, "$.data.id"))
                    .andExpect(jsonPath("$.data.visibility").value("PRIVATE"))
                    .andExpect(jsonPath("$.data.payer.userId").value(admin.id()));
        }

        @Test
        void 비구성원은_가계부의_거래에_접근할_수_없다() throws Exception {
            Long id = create(admin, expense("공용", 1_000, Map.of()));

            api.get(outsider, txUrl).andExpect(status().isNotFound()).andExpect(jsonPath("$.error.code").value("BOOK_NOT_FOUND"));
            api.get(outsider, txUrl + "/{id}", id).andExpect(status().isNotFound());
            api.post(outsider, txUrl, expense("침입", 1_000, Map.of())).andExpect(status().isNotFound());
        }
    }

    @Nested
    @DisplayName("결제자·부담자")
    class Shares {

        @Test
        void 부담자를_지정하지_않으면_구성원_전원_1N이고_나머지는_결제자에게() throws Exception {
            Long id = create(member, expense("장보기", 10_001, Map.of("payerId", admin.id())));

            api.get(member, txUrl + "/{id}", id)
                    .andExpect(jsonPath("$.data.author.userId").value(member.id()))
                    .andExpect(jsonPath("$.data.payer.userId").value(admin.id()))
                    .andExpect(jsonPath("$.data.shareType").value("EQUAL"))
                    .andExpect(jsonPath("$.data.shares[?(@.userId == " + admin.id() + ")].amount").value(contains(5001)))
                    .andExpect(jsonPath("$.data.shares[?(@.userId == " + member.id() + ")].amount").value(contains(5000)));
        }

        @Test
        void 비율과_금액을_지정할_수_있다() throws Exception {
            Long ratio = create(admin, expense("숙소", 200_000, Map.of("shareType", "RATIO", "shares", List.of(
                    Map.of("userId", admin.id(), "ratio", 70), Map.of("userId", member.id(), "ratio", 30)))));
            api.get(admin, txUrl + "/{id}", ratio)
                    .andExpect(jsonPath("$.data.shares[?(@.userId == " + member.id() + ")].amount").value(contains(60000)));

            api.post(admin, txUrl, expense("택시", 30_000, Map.of("shareType", "AMOUNT", "shares", List.of(
                            Map.of("userId", admin.id(), "amount", 20_000), Map.of("userId", member.id(), "amount", 5_000)))))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.code").value("SHARE_AMOUNT_MISMATCH"));
        }

        @Test
        void 결제자와_부담자는_가계부_구성원이어야_한다() throws Exception {
            api.post(admin, txUrl, expense("외부인 결제", 1_000, Map.of("payerId", outsider.id())))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.code").value("INVALID_PARTICIPANT"));
            api.post(admin, txUrl, expense("외부인 부담", 1_000, Map.of("shares", List.of(Map.of("userId", outsider.id())))))
                    .andExpect(jsonPath("$.error.code").value("INVALID_PARTICIPANT"));
        }

        @Test
        void 수입에는_부담_내역이_없다() throws Exception {
            Map<String, Object> income = body("INCOME", "환급", 5_000, Map.of("shareType", "RATIO"));
            Long id = TestApi.longValue(api.post(admin, txUrl, income).andExpect(status().isCreated()).andReturn(), "$.data.id");

            api.get(admin, txUrl + "/{id}", id)
                    .andExpect(jsonPath("$.data.shareType").doesNotExist())
                    .andExpect(jsonPath("$.data.shares", hasSize(0)));
        }

        @Test
        void 다른_가계부의_카테고리나_유형이_다른_카테고리는_쓸_수_없다() throws Exception {
            Long otherBook = api.createSharedBook(outsider, "남의 것");
            MvcResult created = api.post(outsider, "/api/v1/books/{id}/categories",
                    Map.of("type", "EXPENSE", "name", "비밀카테고리"), otherBook).andExpect(status().isCreated()).andReturn();
            Long foreignCategory = TestApi.longValue(created, "$.data.id");
            Long incomeCategory = firstCategory(admin, "INCOME");

            api.post(admin, txUrl, expense("x", 1_000, Map.of("categoryId", foreignCategory)))
                    .andExpect(jsonPath("$.error.code").value("INVALID_CATEGORY"));
            api.post(admin, txUrl, expense("x", 1_000, Map.of("categoryId", incomeCategory)))
                    .andExpect(jsonPath("$.error.code").value("INVALID_CATEGORY"));
        }
    }

    @Nested
    @DisplayName("수정·삭제 권한과 무결성")
    class EditRules {

        @Test
        void 일반_구성원은_남의_공유_거래를_수정할_수_없고_관리자는_가능하다() throws Exception {
            Long adminTx = create(admin, expense("관리자 결제", 10_000, Map.of()));
            Long memberTx = create(member, expense("구성원 결제", 10_000, Map.of()));

            api.get(member, txUrl + "/{id}", adminTx).andExpect(jsonPath("$.data.editable").value(false));
            api.put(member, txUrl + "/{id}", withVersion(expense("수정", 1, Map.of()), 0), adminTx)
                    .andExpect(status().isForbidden());
            api.delete(member, txUrl + "/{id}", adminTx).andExpect(status().isForbidden());

            api.put(admin, txUrl + "/{id}", withVersion(expense("관리자가 수정", 12_000, Map.of()), 0), memberTx)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.title").value("관리자가 수정"))
                    .andExpect(jsonPath("$.data.author.userId").value(member.id()));
        }

        @Test
        void 관리자도_남의_거래_공개_범위는_바꿀_수_없다() throws Exception {
            Long memberTx = create(member, expense("구성원 결제", 10_000, Map.of()));

            api.put(admin, txUrl + "/{id}", withVersion(expense("숨기기", 10_000, Map.of("visibility", "PRIVATE")), 0), memberTx)
                    .andExpect(status().isForbidden());
        }

        @Test
        void 버전이_다르면_동시_수정으로_409() throws Exception {
            Long id = create(admin, expense("원본", 10_000, Map.of()));
            api.put(admin, txUrl + "/{id}", withVersion(expense("첫 수정", 10_000, Map.of()), 0), id)
                    .andExpect(status().isOk());

            api.put(admin, txUrl + "/{id}", withVersion(expense("늦은 수정", 10_000, Map.of()), 0), id)
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.error.code").value("CONCURRENT_MODIFICATION"));
        }

        @Test
        void 부담_내역만_바꿔도_버전이_오르고_같은_부담자를_다시_넣을_수_있다() throws Exception {
            Long id = create(admin, expense("나눔", 10_000, Map.of()));

            MvcResult updated = api.put(admin, txUrl + "/{id}", withVersion(expense("나눔", 10_000, Map.of(
                            "shareType", "AMOUNT", "shares", List.of(
                                    Map.of("userId", admin.id(), "amount", 7_000), Map.of("userId", member.id(), "amount", 3_000)))), 0), id)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.shares[?(@.userId == " + member.id() + ")].amount").value(contains(3000)))
                    .andReturn();
            long newVersion = TestApi.longValue(updated, "$.data.version");
            org.assertj.core.api.Assertions.assertThat(newVersion).isGreaterThan(0);
        }

        @Test
        void 정산에_포함된_거래는_수정과_삭제가_잠긴다() throws Exception {
            Long id = create(admin, expense("정산 대상", 10_000, Map.of()));
            Long settlement = jdbc.queryForObject("""
                    INSERT INTO ledger.settlements (book_id, requester_id, period_start, period_end, total_amount)
                    VALUES (?, ?, DATE '2026-11-01', DATE '2026-11-30', 10000) RETURNING id""", Long.class, bookId, admin.id());
            jdbc.update("UPDATE ledger.transactions SET settlement_id = ? WHERE id = ?", settlement, id);

            api.get(admin, txUrl + "/{id}", id)
                    .andExpect(jsonPath("$.data.locked").value(true))
                    .andExpect(jsonPath("$.data.editable").value(false));
            api.put(admin, txUrl + "/{id}", withVersion(expense("변경", 10_000, Map.of()), 0), id)
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.error.code").value("TRANSACTION_LOCKED_BY_SETTLEMENT"));
            api.delete(admin, txUrl + "/{id}", id)
                    .andExpect(jsonPath("$.error.code").value("TRANSACTION_LOCKED_BY_SETTLEMENT"));
        }

        @Test
        void 삭제한_거래는_목록과_상세에서_사라진다() throws Exception {
            Long id = create(admin, expense("삭제 대상", 10_000, Map.of()));

            api.delete(admin, txUrl + "/{id}", id).andExpect(status().isOk());

            api.get(admin, txUrl + "/{id}", id).andExpect(status().isNotFound());
            api.get(admin, txUrl + "?from=" + DATE + "&to=" + DATE).andExpect(jsonPath("$.data.totalElements").value(0));
        }

        @Test
        void 금액은_원_단위_10억_이하여야_한다() throws Exception {
            api.post(admin, txUrl, expense("너무 큼", 1_000_000_001L, Map.of()))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.code").value("INVALID_AMOUNT"));
        }
    }

    @Nested
    @DisplayName("목록·필터·달력")
    class Query {

        @Test
        void 유형_키워드_결제자_기간_필터와_페이지네이션() throws Exception {
            create(admin, expense("마트 100%할인", 10_000, Map.of()));
            create(member, expense("편의점", 2_000, Map.of("payerId", member.id())));
            create(admin, body("INCOME", "월급", 3_000_000, Map.of()));
            create(admin, expense("지난달", 1_000, Map.of("transactionDate", "2026-10-31")));

            String nov = "&from=2026-11-01&to=2026-11-30";
            api.get(admin, txUrl + "?type=EXPENSE" + nov).andExpect(jsonPath("$.data.totalElements").value(2));
            api.get(admin, txUrl + "?keyword=100%" + nov)   // '%' 는 와일드카드가 아닌 문자로 검색 (URL 인코딩은 MockMvc 가 처리)
                    .andExpect(jsonPath("$.data.content", hasSize(1)))
                    .andExpect(jsonPath("$.data.content[0].title").value("마트 100%할인"));
            api.get(admin, txUrl + "?memberId=" + member.id() + nov).andExpect(jsonPath("$.data.totalElements").value(1));
            api.get(admin, txUrl + "?size=2" + nov)
                    .andExpect(jsonPath("$.data.content", hasSize(2)))
                    .andExpect(jsonPath("$.data.hasNext").value(true))
                    .andExpect(jsonPath("$.data.totalElements").value(3));
            api.get(admin, txUrl + "?from=2026-01-01&to=2027-06-01").andExpect(jsonPath("$.error.code").value("INVALID_DATE_RANGE"));
        }

        @Test
        void 달력은_일자별_합계와_월_합계를_준다() throws Exception {
            create(admin, expense("a", 10_000, Map.of("transactionDate", "2026-11-01")));
            create(admin, expense("b", 5_000, Map.of("transactionDate", "2026-11-01")));
            create(admin, body("INCOME", "c", 100_000, Map.of("transactionDate", "2026-11-15")));

            api.get(admin, "/api/v1/books/{id}/calendar?month=2026-11", bookId)
                    .andExpect(jsonPath("$.data.month").value("2026-11"))
                    .andExpect(jsonPath("$.data.days", hasSize(2)))
                    .andExpect(jsonPath("$.data.days[0].date").value("2026-11-01"))
                    .andExpect(jsonPath("$.data.days[0].expense").value(15000))
                    .andExpect(jsonPath("$.data.days[0].income").value(0))
                    .andExpect(jsonPath("$.data.income").value(100000))
                    .andExpect(jsonPath("$.data.net").value(85000))
                    .andExpect(jsonPath("$.data.privateIncome").value(0))
                    .andExpect(jsonPath("$.data.privateExpense").value(0));
        }
    }

    @Nested
    @DisplayName("카테고리·결제 수단")
    class References {

        @Test
        void 시스템_항목에_가계부_항목이_더해지고_관리자만_추가할_수_있다() throws Exception {
            api.get(member, "/api/v1/books/{id}/categories?type=EXPENSE", bookId).andExpect(jsonPath("$.data", hasSize(17)));
            api.post(member, "/api/v1/books/{id}/categories", Map.of("type", "EXPENSE", "name", "육아"), bookId)
                    .andExpect(status().isForbidden());
            api.post(admin, "/api/v1/books/{id}/categories", Map.of("type", "EXPENSE", "name", "육아"), bookId)
                    .andExpect(status().isCreated());
            api.post(admin, "/api/v1/books/{id}/categories", Map.of("type", "EXPENSE", "name", "식비"), bookId)
                    .andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("DUPLICATE_NAME"));
            api.get(member, "/api/v1/books/{id}/categories?type=EXPENSE", bookId).andExpect(jsonPath("$.data", hasSize(18)));

            api.get(member, "/api/v1/books/{id}/payment-methods", bookId).andExpect(jsonPath("$.data", hasSize(4)));
            api.post(admin, "/api/v1/books/{id}/payment-methods", Map.of("kind", "CREDIT_CARD", "name", "공용카드"), bookId)
                    .andExpect(status().isCreated());
            api.get(member, "/api/v1/books/{id}/payment-methods", bookId).andExpect(jsonPath("$.data", hasSize(5)));
        }
    }

    @Nested
    @DisplayName("공개 범위 일괄 변경 (D-46)")
    class BulkVisibility {

        @Test
        void 나만_보기를_한꺼번에_함께_보기로_바꾸면_지출은_결제자_나_전원_1N() throws Exception {
            Long expenseA = create(member, expense("선물", 10_001, Map.of("visibility", "PRIVATE")));
            Long expenseB = create(member, expense("간식", 3_000, Map.of("visibility", "PRIVATE")));
            Long income = create(member, body("INCOME", "용돈", 5_000, Map.of("visibility", "PRIVATE")));
            Long already = create(member, expense("이미 공개", 1_000, Map.of()));

            api.patch(member, txUrl + "/visibility", Map.of(
                            "transactionIds", List.of(expenseA, expenseB, income, already, expenseA), "visibility", "BOOK"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.changed").value(3))
                    .andExpect(jsonPath("$.data.unchanged").value(1));

            // 다른 구성원에게 보이고, 지출은 결제자 나 + 구성원 전원 1/N (나머지 1원은 결제자)
            api.get(admin, txUrl + "?from=" + DATE + "&to=" + DATE)
                    .andExpect(jsonPath("$.data.content", hasSize(4)));
            api.get(admin, txUrl + "/{id}", expenseA)
                    .andExpect(jsonPath("$.data.visibility").value("BOOK"))
                    .andExpect(jsonPath("$.data.payer.userId").value(member.id()))
                    .andExpect(jsonPath("$.data.shareType").value("EQUAL"))
                    .andExpect(jsonPath("$.data.shares[?(@.userId == " + member.id() + ")].amount").value(contains(5001)))
                    .andExpect(jsonPath("$.data.shares[?(@.userId == " + admin.id() + ")].amount").value(contains(5000)))
                    .andExpect(jsonPath("$.data.version").value(1));
            api.get(admin, txUrl + "/{id}", income)
                    .andExpect(jsonPath("$.data.visibility").value("BOOK"))
                    .andExpect(jsonPath("$.data.shares", hasSize(0)));
            api.get(member, txUrl + "/{id}", already).andExpect(jsonPath("$.data.version").value(0));
        }

        @Test
        void 함께_보기를_나만_보기로_바꾸면_결제자와_부담자는_나로_돌아온다() throws Exception {
            Long id = create(member, expense("대신 결제", 8_000, Map.of("payerId", admin.id())));

            api.patch(member, txUrl + "/visibility", Map.of("transactionIds", List.of(id), "visibility", "PRIVATE"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.changed").value(1));

            api.get(member, txUrl + "/{id}", id)
                    .andExpect(jsonPath("$.data.visibility").value("PRIVATE"))
                    .andExpect(jsonPath("$.data.payer.userId").value(member.id()))
                    .andExpect(jsonPath("$.data.shares", hasSize(1)))
                    .andExpect(jsonPath("$.data.shares[0].userId").value(member.id()))
                    .andExpect(jsonPath("$.data.shares[0].amount").value(8000));
            api.get(admin, txUrl + "/{id}", id).andExpect(status().isNotFound());
        }

        @Test
        void 하나라도_바꿀_수_없으면_아무것도_바꾸지_않는다() throws Exception {
            Long mine = create(member, expense("내 거래", 1_000, Map.of("visibility", "PRIVATE")));
            Long adminShared = create(admin, expense("관리자 공개", 1_000, Map.of()));
            Long adminPrivate = create(admin, expense("관리자 비밀", 1_000, Map.of("visibility", "PRIVATE")));
            Long locked = create(member, expense("정산됨", 1_000, Map.of()));
            Long settlement = jdbc.queryForObject("""
                    INSERT INTO ledger.settlements (book_id, requester_id, period_start, period_end, total_amount)
                    VALUES (?, ?, DATE '2026-11-01', DATE '2026-11-30', 1000) RETURNING id""", Long.class, bookId, admin.id());
            jdbc.update("UPDATE ledger.transactions SET settlement_id = ? WHERE id = ?", settlement, locked);

            String url = txUrl + "/visibility";
            // 남이 쓴 공개 거래 → 403 (관리자라도 남의 공개 범위는 못 바꿈)
            api.patch(member, url, Map.of("transactionIds", List.of(mine, adminShared), "visibility", "BOOK"))
                    .andExpect(status().isForbidden());
            // 남의 나만 보기 거래·없는 거래 → 404 (존재 비노출)
            api.patch(member, url, Map.of("transactionIds", List.of(mine, adminPrivate), "visibility", "BOOK"))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.error.code").value("TRANSACTION_NOT_FOUND"));
            api.patch(member, url, Map.of("transactionIds", List.of(mine, 999_999L), "visibility", "BOOK"))
                    .andExpect(status().isNotFound());
            // 정산에 묶인 거래 → 409
            api.patch(member, url, Map.of("transactionIds", List.of(mine, locked), "visibility", "PRIVATE"))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.error.code").value("TRANSACTION_LOCKED_BY_SETTLEMENT"));

            api.get(member, txUrl + "/{id}", mine)
                    .andExpect(jsonPath("$.data.visibility").value("PRIVATE"))
                    .andExpect(jsonPath("$.data.version").value(0));
            api.get(member, txUrl + "/{id}", locked).andExpect(jsonPath("$.data.visibility").value("BOOK"));
        }

        @Test
        void 공유_가계부_구성원만_한_번에_100건까지() throws Exception {
            Long mine = create(member, expense("내 거래", 1_000, Map.of("visibility", "PRIVATE")));

            String personalUrl = "/api/v1/books/" + member.personalBookId() + "/transactions/visibility";
            api.patch(member, personalUrl, Map.of("transactionIds", List.of(1L), "visibility", "BOOK"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.code").value("PERSONAL_BOOK_RESTRICTED"));
            api.patch(outsider, txUrl + "/visibility", Map.of("transactionIds", List.of(mine), "visibility", "BOOK"))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.error.code").value("BOOK_NOT_FOUND"));
            api.patch(member, txUrl + "/visibility", Map.of("transactionIds", List.of(), "visibility", "BOOK"))
                    .andExpect(status().isBadRequest());
            api.patch(member, txUrl + "/visibility", Map.of("transactionIds", List.of(mine)))
                    .andExpect(status().isBadRequest());
            List<Long> tooMany = java.util.stream.LongStream.rangeClosed(1, 101).boxed().toList();
            api.patch(member, txUrl + "/visibility", Map.of("transactionIds", tooMany, "visibility", "BOOK"))
                    .andExpect(status().isBadRequest());
        }
    }

    // ------------------------------------------------------------------ helpers

    private Long create(TestUser user, Map<String, Object> body) throws Exception {
        return TestApi.longValue(api.post(user, txUrl, body).andExpect(status().isCreated()).andReturn(), "$.data.id");
    }

    private Long firstCategory(TestUser user, String type) throws Exception {
        return TestApi.longValue(api.get(user, "/api/v1/books/{id}/categories?type=" + type, bookId).andReturn(), "$.data[0].id");
    }

    private static Map<String, Object> expense(String title, long amount, Map<String, Object> extra) {
        return body("EXPENSE", title, amount, extra);
    }

    private static Map<String, Object> body(String type, String title, long amount, Map<String, Object> extra) {
        Map<String, Object> body = new HashMap<>();
        body.put("type", type);
        body.put("title", title);
        body.put("amount", amount);
        body.put("transactionDate", LocalDate.parse(DATE).toString());
        body.putAll(extra);
        return body;
    }

    private static Map<String, Object> withVersion(Map<String, Object> body, long version) {
        Map<String, Object> copy = new HashMap<>(body);
        copy.put("version", version);
        return copy;
    }
}
