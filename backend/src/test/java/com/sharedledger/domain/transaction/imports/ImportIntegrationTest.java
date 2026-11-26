package com.sharedledger.domain.transaction.imports;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jayway.jsonpath.JsonPath;
import com.sharedledger.support.IntegrationTest;
import com.sharedledger.support.TestApi;
import com.sharedledger.support.TestApi.TestUser;

/**
 * 명세서 가져오기 통합 테스트 (D-35, D-36).
 * 공유 가계부(A=ADMIN, B=MEMBER)에 A 가 카드 명세서를 가져온다.
 */
@IntegrationTest
class ImportIntegrationTest {

    /** 같은 날 같은 가게 두 번 + 다른 가게 + 환불 + 합계 행 */
    private static final String CARD_CSV = """
            OO카드 이용내역
            이용일자,가맹점명,이용금액
            2026-11-03,스타벅스 강남점,"4,500"
            2026-11-03,스타벅스 강남점,"4,500"
            2026-11-04,김밥천국,"8,000"
            2026-11-05,환불가게,"-3,000"
            합계,,"14,000"
            """;

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;

    private TestApi api;
    private TestUser a;
    private TestUser b;
    private Long bookId;
    private String base;

    @BeforeEach
    void setUp() throws Exception {
        api = new TestApi(mockMvc, objectMapper);
        a = api.signup("A");
        b = api.signup("B");
        bookId = api.createSharedBook(a, "가져오기 테스트");
        api.join(b, api.createCodeInvitation(a, bookId, null));
        base = "/api/v1/books/" + bookId;
    }

    @Test
    void 미리보기는_열을_알아보고_합계_행은_빼고_환불은_기본_제외로_표시한다() throws Exception {
        preview(a, bookId, CARD_CSV)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.autoDetected").value(true))
                .andExpect(jsonPath("$.data.headerRow").value(1))
                .andExpect(jsonPath("$.data.fileName").value("card.csv"))
                .andExpect(jsonPath("$.data.rows", hasSize(4)))
                .andExpect(jsonPath("$.data.rows[*].status").value(contains("READY", "READY", "READY", "CANCELLED")))
                .andExpect(jsonPath("$.data.rows[*].occurrence").value(contains(0, 1, 0, 0)))
                .andExpect(jsonPath("$.data.rows[0].rowNumber").value(3))
                .andExpect(jsonPath("$.data.rows[0].amount").value(4500))
                .andExpect(jsonPath("$.data.rows[3].amount").value(3000));

        // 미리보기는 아무것도 저장하지 않는다
        api.get(a, base + "/transactions?from=2026-11-01&to=2026-11-30")
                .andExpect(jsonPath("$.data.content", hasSize(0)));
    }

    @Test
    void 등록하면_공유_거래로_들어가_구성원이_나눠_부담하고_같은_파일은_두_번_들어가지_않는다() throws Exception {
        List<Map<String, Object>> rows = readyRows(preview(a, bookId, CARD_CSV).andReturn());

        MvcResult committed = commit(a, bookId, rows, Map.of())
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.created").value(3))
                .andExpect(jsonPath("$.data.skipped").value(0))
                .andReturn();
        Long batchId = TestApi.longValue(committed, "$.data.batchId");

        MvcResult list = api.get(b, base + "/transactions?from=2026-11-01&to=2026-11-30")
                .andExpect(jsonPath("$.data.content", hasSize(3)))
                .andExpect(jsonPath("$.data.content[*].imported").value(contains(true, true, true)))
                .andExpect(jsonPath("$.data.content[*].visibility").value(contains("BOOK", "BOOK", "BOOK")))
                .andReturn();
        Integer txId = JsonPath.read(TestApi.body(list), "$.data.content[0].id");
        api.get(b, base + "/transactions/{id}", txId)
                .andExpect(jsonPath("$.data.shareType").value("EQUAL"))
                .andExpect(jsonPath("$.data.shares", hasSize(2)))
                .andExpect(jsonPath("$.data.payer.userId").value(a.id()))
                .andExpect(jsonPath("$.data.imported").value(true));

        // 같은 파일을 다시 올리면 "이미 가져옴", 그대로 등록해도 들어가지 않는다
        preview(a, bookId, CARD_CSV)
                .andExpect(jsonPath("$.data.rows[*].status").value(contains("IMPORTED", "IMPORTED", "IMPORTED", "CANCELLED")));
        commit(a, bookId, rows, Map.of())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("IMPORT_NO_ROWS"));

        api.get(a, base + "/imports")
                .andExpect(jsonPath("$.data", hasSize(1)))
                .andExpect(jsonPath("$.data[0].id").value(batchId))
                .andExpect(jsonPath("$.data[0].rowCount").value(3))
                .andExpect(jsonPath("$.data[0].remaining").value(3))
                .andExpect(jsonPath("$.data[0].fileName").value("card.csv"));
        api.get(b, base + "/imports").andExpect(jsonPath("$.data", hasSize(0)));     // 가져온 사람만 본다
    }

    @Test
    void 이미_있는_거래와_같으면_중복_의심이고_다른_사람의_나만_보기_거래와는_비교하지_않는다() throws Exception {
        // B 가 공유로 김밥천국을 먼저 적어 둠 → 중복 의심
        api.post(b, base + "/transactions", Map.of("type", "EXPENSE", "title", "김밥 천국", "amount", 8000,
                "transactionDate", "2026-11-04")).andExpect(status().isCreated());
        // B 의 나만 보기 스타벅스 → A 의 미리보기에 드러나면 안 된다 (핵심 정책 4)
        api.post(b, base + "/transactions", Map.of("type", "EXPENSE", "title", "스타벅스 강남점", "amount", 4500,
                "transactionDate", "2026-11-03", "visibility", "PRIVATE")).andExpect(status().isCreated());

        preview(a, bookId, CARD_CSV)
                .andExpect(jsonPath("$.data.rows[*].status").value(contains("READY", "READY", "DUPLICATE", "CANCELLED")));
    }

    @Test
    void 개인_가계부로_가져오면_나만_보기로_저장되고_고른_카테고리를_기억한다() throws Exception {
        Long personal = a.personalBookId();
        Long food = TestApi.longValue(api.get(a, "/api/v1/books/{id}/categories?type=EXPENSE", personal).andReturn(), "$.data[0].id");
        List<Map<String, Object>> rows = readyRows(preview(a, personal, CARD_CSV).andReturn());
        rows.forEach(r -> {
            r.put("visibility", "BOOK");
            r.put("categoryId", food);
        });

        commit(a, personal, rows, Map.of()).andExpect(status().isCreated());

        api.get(a, "/api/v1/books/{id}/transactions?from=2026-11-01&to=2026-11-30", personal)
                .andExpect(jsonPath("$.data.content[*].visibility").value(contains("PRIVATE", "PRIVATE", "PRIVATE")));
        String other = CARD_CSV.replace("2026-11-0", "2026-10-1");
        preview(a, personal, other)
                .andExpect(jsonPath("$.data.rows[0].status").value("READY"))
                .andExpect(jsonPath("$.data.rows[0].suggestedCategoryId").value(food))
                .andExpect(jsonPath("$.data.rows[2].suggestedCategoryId").value(food));
    }

    @Test
    void 되돌리면_정산에_포함된_거래만_남기고_지운다() throws Exception {
        List<Map<String, Object>> rows = readyRows(preview(a, bookId, CARD_CSV).andReturn());
        rows.get(2).put("visibility", "PRIVATE");      // 김밥천국은 나만 보기 → 정산 대상 아님
        Long batchId = TestApi.longValue(commit(a, bookId, rows, Map.of()).andReturn(), "$.data.batchId");
        api.post(a, base + "/settlements", Map.of("from", "2026-11-01", "to", "2026-11-03"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.transactions", hasSize(2)));

        api.delete(b, base + "/imports/{id}", batchId).andExpect(status().isNotFound());   // 가져온 사람만
        api.delete(a, base + "/imports/{id}", batchId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.deleted").value(1))
                .andExpect(jsonPath("$.data.keptLocked").value(2));
        api.delete(a, base + "/imports/{id}", batchId)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("IMPORT_ALREADY_REVERTED"));

        api.get(a, base + "/imports")
                .andExpect(jsonPath("$.data[0].revertedAt").isString())
                .andExpect(jsonPath("$.data[0].remaining").value(2))
                .andExpect(jsonPath("$.data[0].locked").value(2));
        // 지운 행은 다시 가져올 수 있다
        preview(a, bookId, CARD_CSV)
                .andExpect(jsonPath("$.data.rows[*].status").value(contains("IMPORTED", "IMPORTED", "READY", "CANCELLED")));
    }

    @Test
    void 머리글을_못_알아보면_열_목록을_주고_직접_고른_열로_읽는다() throws Exception {
        String csv = "A,B,C\n2026-11-03,마트,12000\n2026-11-04,약국,3500\n";

        preview(a, bookId, csv)
                .andExpect(jsonPath("$.data.autoDetected").value(false))
                .andExpect(jsonPath("$.data.mapping").doesNotExist())
                .andExpect(jsonPath("$.data.rows", hasSize(0)))
                .andExpect(jsonPath("$.data.columns", hasSize(3)))
                .andExpect(jsonPath("$.data.samples", hasSize(3)));

        // 열을 고르기 전에 머리글 줄만 바꾸면 그 줄 기준 열 이름·예시만 다시 준다
        preview(a, bookId, csv, Map.of("headerRow", "0"))
                .andExpect(jsonPath("$.data.mapping").doesNotExist())
                .andExpect(jsonPath("$.data.headerRow").value(0))
                .andExpect(jsonPath("$.data.columns[*].label").value(contains("A", "B", "C")))
                .andExpect(jsonPath("$.data.samples", hasSize(2)));
        preview(a, bookId, csv, Map.of("headerRow", "7"))
                .andExpect(jsonPath("$.error.code").value("IMPORT_INVALID_MAPPING"));

        preview(a, bookId, csv, Map.of("headerRow", "0", "date", "0", "title", "1", "amount", "2"))
                .andExpect(jsonPath("$.data.columns[*].label").value(contains("A", "B", "C")))
                .andExpect(jsonPath("$.data.rows", hasSize(2)))
                .andExpect(jsonPath("$.data.rows[1].title").value("약국"));
        preview(a, bookId, csv, Map.of("date", "0", "title", "9", "amount", "2"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("IMPORT_INVALID_MAPPING"));
    }

    @Test
    void 구성원이_아니면_404_큰_파일과_엑셀이_아닌_파일은_거절한다() throws Exception {
        TestUser outsider = api.signup("Outsider");
        preview(outsider, bookId, CARD_CSV).andExpect(status().isNotFound());
        api.get(outsider, base + "/imports").andExpect(status().isNotFound());

        byte[] big = new byte[5 * 1024 * 1024 + 1];
        java.util.Arrays.fill(big, (byte) 'a');
        upload(a, bookId, new MockMultipartFile("file", "big.csv", "text/csv", big), Map.of())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("IMPORT_FILE_TOO_LARGE"));
        byte[] pdf = "%PDF-1.7\n\u0000\u0001binary".getBytes(StandardCharsets.ISO_8859_1);
        upload(a, bookId, new MockMultipartFile("file", "card.xlsx", "application/pdf", pdf), Map.of())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("IMPORT_FILE_UNSUPPORTED"));
    }

    @Test
    void 등록_요청의_잘못된_카테고리는_몇_번째_줄인지_알려주고_아무것도_넣지_않는다() throws Exception {
        List<Map<String, Object>> rows = readyRows(preview(a, bookId, CARD_CSV).andReturn());
        rows.get(1).put("categoryId", 999_999);

        commit(a, bookId, rows, Map.of())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_CATEGORY"))
                .andExpect(jsonPath("$.error.message").value(org.hamcrest.Matchers.startsWith("4번째 줄")));
        api.get(a, base + "/transactions?from=2026-11-01&to=2026-11-30")
                .andExpect(jsonPath("$.data.content", hasSize(0)));
    }

    /** 결제 문자 두 개 + 승인취소 (연도를 적어 테스트 날짜와 무관하게) */
    private static final String SMS = """
            [Web발신]
            신한카드(1234)승인 홍*동 12,500원(일시불)2026/11/10 13:45 스타벅스 누적1,234,567원
            [Web발신]
            신한카드(1234)승인 홍*동 8,000원(일시불)2026/11/11 12:10 김밥천국 누적1,242,567원
            [Web발신]
            신한카드(1234)승인취소 홍*동 8,000원 2026/11/11 12:20 김밥천국
            """;

    @Test
    void 결제_문자를_붙여넣으면_거래_후보를_찾고_문자로_가져온_기록이_남는다() throws Exception {
        MvcResult preview = textPreview(a, bookId, SMS)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.fileName").isEmpty())
                .andExpect(jsonPath("$.data.rows[*].title").value(contains("스타벅스", "김밥천국", "김밥천국")))
                .andExpect(jsonPath("$.data.rows[*].status").value(contains("READY", "READY", "CANCELLED")))
                .andExpect(jsonPath("$.data.rows[*].rowNumber").value(contains(1, 2, 3)))
                .andReturn();

        commit(a, bookId, readyRows(preview), Map.of("source", "TEXT", "fileName", "무시됨"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.created").value(2));

        api.get(b, base + "/transactions?from=2026-11-01&to=2026-11-30")
                .andExpect(jsonPath("$.data.content", hasSize(2)))
                .andExpect(jsonPath("$.data.content[*].imported").value(contains(true, true)));
        api.get(a, base + "/imports")
                .andExpect(jsonPath("$.data[0].source").value("TEXT"))
                .andExpect(jsonPath("$.data[0].fileName").isEmpty())
                .andExpect(jsonPath("$.data[0].rowCount").value(2));

        // 같은 문자를 다시 붙여넣으면 이미 가져온 것으로 나온다
        textPreview(a, bookId, SMS)
                .andExpect(jsonPath("$.data.rows[*].status").value(contains("IMPORTED", "IMPORTED", "CANCELLED")));
    }

    @Test
    void 결제_문자는_구성원만_읽을_수_있고_빈_글과_금액이_없는_글은_거절한다() throws Exception {
        TestUser outsider = api.signup("Outsider");
        textPreview(outsider, bookId, SMS).andExpect(status().isNotFound());

        textPreview(a, bookId, "  ").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"));
        textPreview(a, bookId, "안녕하세요 반갑습니다").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("IMPORT_NO_ROWS"));
        textPreview(a, bookId, "가".repeat(20_001)).andExpect(status().isBadRequest());
    }

    // ------------------------------------------------------------------ helpers

    private ResultActions preview(TestUser user, Long book, String csv) throws Exception {
        return preview(user, book, csv, Map.of());
    }

    private ResultActions preview(TestUser user, Long book, String csv, Map<String, String> params) throws Exception {
        return upload(user, book, new MockMultipartFile("file", "card.csv", "text/csv", csv.getBytes(StandardCharsets.UTF_8)), params);
    }

    private ResultActions textPreview(TestUser user, Long book, String text) throws Exception {
        return api.post(user, "/api/v1/books/{id}/imports/text-preview", Map.of("text", text), book);
    }

    private ResultActions upload(TestUser user, Long book, MockMultipartFile file, Map<String, String> params) throws Exception {
        MockMultipartHttpServletRequestBuilder req = multipart("/api/v1/books/{id}/imports/preview", book).file(file);
        params.forEach(req::param);
        req.header(HttpHeaders.AUTHORIZATION, user.bearer());
        return mockMvc.perform(req);
    }

    private ResultActions commit(TestUser user, Long book, List<Map<String, Object>> rows, Map<String, Object> extra) throws Exception {
        Map<String, Object> body = new HashMap<>(Map.of("fileName", "card.csv", "rows", rows));
        body.putAll(extra);
        return api.post(user, "/api/v1/books/{id}/imports", body, book);
    }

    /** 미리보기에서 READY 행을 등록 요청 형식으로 */
    private static List<Map<String, Object>> readyRows(MvcResult preview) throws Exception {
        List<Map<String, Object>> rows = JsonPath.read(TestApi.body(preview), "$.data.rows[?(@.status == 'READY')]");
        List<Map<String, Object>> result = new ArrayList<>();
        for (Map<String, Object> r : rows) {
            Map<String, Object> row = new HashMap<>();
            row.put("rowNumber", r.get("rowNumber"));
            row.put("transactionDate", r.get("date"));
            row.put("title", r.get("title"));
            row.put("amount", r.get("amount"));
            row.put("type", r.get("type"));
            row.put("occurrence", r.get("occurrence"));
            result.add(row);
        }
        return result;
    }
}
