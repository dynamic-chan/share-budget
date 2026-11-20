package com.sharedledger.domain.category;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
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
 * 카테고리 관리 (D-40): 세부 항목(2단계), 가계부별 기본 카테고리 숨기기, 사용 건수.
 * 공유 가계부: A = 관리자, B = 구성원.
 */
@IntegrationTest
class CategoryIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;

    private TestApi api;
    private TestUser a;
    private TestUser b;
    private Long bookId;
    private String categories;
    private Long food;      // 시스템 '식비'
    private Long transit;   // 시스템 '교통'

    @BeforeEach
    void setUp() throws Exception {
        api = new TestApi(mockMvc, objectMapper);
        a = api.signup("A");
        b = api.signup("B");
        bookId = api.createSharedBook(a, "생활비");
        api.join(b, api.createCodeInvitation(a, bookId, null));
        categories = "/api/v1/books/" + bookId + "/categories";
        food = systemId("식비");
        transit = systemId("교통");
    }

    @Test
    void 세부_항목은_같은_상위_안에서만_이름이_겹치면_안_되고_2단계까지다() throws Exception {
        Long eatOut = createChild(a, food, "외식");
        api.post(a, categories, child(food, "외식")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("DUPLICATE_NAME"));
        createChild(a, transit, "외식");   // 다른 상위면 같은 이름 허용

        api.post(a, categories, child(eatOut, "점심")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_CATEGORY"));
        api.post(a, categories, Map.of("type", "INCOME", "name", "x", "parentId", food)).andExpect(status().isBadRequest());
        api.post(b, categories, child(food, "배달")).andExpect(status().isForbidden());

        api.get(b, categories + "?type=EXPENSE")
                .andExpect(jsonPath("$.data[?(@.id == " + eatOut + ")].parentId").value(contains(food.intValue())))
                .andExpect(jsonPath("$.data[?(@.id == " + eatOut + ")].system").value(contains(false)));
    }

    @Test
    void 통계는_세부_항목을_상위로_묶고_세부_내역을_함께_준다() throws Exception {
        Long eatOut = createChild(a, food, "외식");
        Long delivery = createChild(a, food, "배달");
        String tx = "/api/v1/books/" + bookId + "/transactions";
        api.post(a, tx, tx(20_000, eatOut)).andExpect(status().isCreated());
        api.post(a, tx, tx(10_000, delivery)).andExpect(status().isCreated());
        api.post(a, tx, tx(5_000, food)).andExpect(status().isCreated());
        api.post(a, tx, tx(3_000, transit)).andExpect(status().isCreated());

        api.get(b, "/api/v1/books/" + bookId + "/stats/categories?month=2026-11&type=EXPENSE")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(38000))
                .andExpect(jsonPath("$.data.categories", hasSize(2)))
                .andExpect(jsonPath("$.data.categories[0].categoryId").value(food))
                .andExpect(jsonPath("$.data.categories[0].name").value("식비"))
                .andExpect(jsonPath("$.data.categories[0].amount").value(35000))
                .andExpect(jsonPath("$.data.categories[0].count").value(3))
                .andExpect(jsonPath("$.data.categories[0].children[*].name").value(contains("외식", "배달", "세부 미지정")))
                .andExpect(jsonPath("$.data.categories[0].children[0].ratio").value(57.1))
                .andExpect(jsonPath("$.data.categories[1].children", empty()));

        // 상위로 거르면 세부 항목 거래도 나온다
        api.get(b, tx + "?from=2026-11-01&to=2026-11-30&categoryIds=" + food)
                .andExpect(jsonPath("$.data.content", hasSize(3)));
        api.get(b, tx + "?from=2026-11-01&to=2026-11-30&categoryIds=" + eatOut)
                .andExpect(jsonPath("$.data.content", hasSize(1)))
                .andExpect(jsonPath("$.data.content[0].category.parentId").value(food))
                .andExpect(jsonPath("$.data.content[0].category.parentName").value("식비"));
    }

    @Test
    void 상위_예산은_세부_항목_지출을_포함하고_세부_예산은_그_항목만_센다() throws Exception {
        Long eatOut = createChild(a, food, "외식");
        String tx = "/api/v1/books/" + bookId + "/transactions";
        api.post(a, tx, tx(20_000, eatOut)).andExpect(status().isCreated());
        api.post(a, tx, tx(5_000, food)).andExpect(status().isCreated());

        api.put(a, "/api/v1/books/" + bookId + "/budgets", Map.of("month", "2026-11", "categories", List.of(
                Map.of("categoryId", food, "amount", 100_000), Map.of("categoryId", eatOut, "amount", 30_000))))
                .andExpect(status().isOk());
        api.get(b, "/api/v1/books/" + bookId + "/budgets?month=2026-11")
                .andExpect(jsonPath("$.data.categories[*].categoryName").value(contains("식비", "식비 › 외식")))
                .andExpect(jsonPath("$.data.categories[0].spent").value(25000))
                .andExpect(jsonPath("$.data.categories[1].spent").value(20000));
    }

    @Test
    void 기본_카테고리는_가계부별로_숨기고_다시_보일_수_있다() throws Exception {
        Long eatOut = createChild(a, food, "외식");
        api.post(b, categories + "/hidden", Map.of("categoryIds", List.of(food))).andExpect(status().isForbidden());
        api.post(a, categories + "/hidden", Map.of("categoryIds", List.of(food, transit))).andExpect(status().isOk());
        api.post(a, categories + "/hidden", Map.of("categoryIds", List.of(food))).andExpect(status().isOk());   // 다시 숨겨도 그대로

        api.get(b, categories + "?type=EXPENSE")
                .andExpect(jsonPath("$.data[?(@.hidden == true)].id").value(contains(food.intValue(), transit.intValue(), eatOut.intValue())));
        // 다른 가계부(개인 가계부)에는 영향 없음
        api.get(a, "/api/v1/books/" + a.personalBookId() + "/categories?type=EXPENSE")
                .andExpect(jsonPath("$.data[?(@.hidden == true)]", empty()));

        // 숨겨도 기록은 할 수 있다 (숨기기는 고르기 목록 설정)
        api.post(a, "/api/v1/books/" + bookId + "/transactions", tx(1_000, food)).andExpect(status().isCreated());

        Long custom = createTop(a, "육아");
        api.post(a, categories + "/hidden", Map.of("categoryIds", List.of(custom))).andExpect(status().isBadRequest());

        api.delete(b, categories + "/hidden/" + food).andExpect(status().isForbidden());
        api.delete(a, categories + "/hidden/" + food).andExpect(status().isOk());
        api.get(b, categories + "?type=EXPENSE")
                .andExpect(jsonPath("$.data[?(@.hidden == true)].id").value(contains(transit.intValue())));
    }

    @Test
    void 사용_건수는_내가_볼_수_있는_거래만_센다() throws Exception {
        String tx = "/api/v1/books/" + bookId + "/transactions";
        Map<String, Object> secret = tx(9_000, transit);
        secret.put("visibility", "PRIVATE");
        api.post(b, tx, secret).andExpect(status().isCreated());
        api.post(a, tx, tx(1_000, food)).andExpect(status().isCreated());

        api.get(a, categories + "/usage")
                .andExpect(jsonPath("$.data[*].categoryId").value(contains(food.intValue())));
        api.get(b, categories + "/usage")
                .andExpect(jsonPath("$.data[*].categoryId", hasItem(transit.intValue())))
                .andExpect(jsonPath("$.data", hasSize(2)));
    }

    @Test
    void 상위_카테고리를_지우면_세부_항목도_사라지고_다른_가계부_카테고리는_건드릴_수_없다() throws Exception {
        Long kids = createTop(a, "육아");
        Long diapers = createChild(a, kids, "기저귀");
        api.delete(a, categories + "/" + kids).andExpect(status().isOk());
        api.get(a, categories + "?type=EXPENSE")
                .andExpect(jsonPath("$.data[*].id", not(hasItem(kids.intValue()))))
                .andExpect(jsonPath("$.data[*].id", not(hasItem(diapers.intValue()))));

        // 다른 가계부의 카테고리를 상위로 쓸 수 없다
        Long mine = TestApi.longValue(api.post(a, "/api/v1/books/" + a.personalBookId() + "/categories",
                Map.of("type", "EXPENSE", "name", "취미")).andReturn(), "$.data.id");
        api.post(a, categories, child(mine, "캠핑")).andExpect(status().isNotFound());
    }

    // ------------------------------------------------------------------ helpers

    private Long systemId(String name) throws Exception {
        List<Integer> ids = TestApi.read(api.get(a, categories + "?type=EXPENSE").andReturn(),
                "$.data[?(@.name == '" + name + "' && @.system == true)].id");
        return ids.get(0).longValue();
    }

    private Long createTop(TestUser user, String name) throws Exception {
        return TestApi.longValue(api.post(user, categories, Map.of("type", "EXPENSE", "name", name))
                .andExpect(status().isCreated()).andReturn(), "$.data.id");
    }

    private Long createChild(TestUser user, Long parentId, String name) throws Exception {
        return TestApi.longValue(api.post(user, categories, child(parentId, name))
                .andExpect(status().isCreated()).andReturn(), "$.data.id");
    }

    private static Map<String, Object> child(Long parentId, String name) {
        return Map.of("type", "EXPENSE", "name", name, "parentId", parentId);
    }

    private static Map<String, Object> tx(long amount, Long categoryId) {
        return new HashMap<>(Map.of("type", "EXPENSE", "title", "t-" + amount, "amount", amount,
                "transactionDate", "2026-11-10", "categoryId", categoryId));
    }
}
