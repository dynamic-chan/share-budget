package com.sharedledger.support;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jayway.jsonpath.JsonPath;

/**
 * 통합 테스트용 API 클라이언트. 실제 API 로 사용자·가계부·초대를 만들어 시나리오를 준비한다.
 * 테스트끼리 데이터가 섞이지 않도록 이메일은 매번 고유하게 만든다.
 */
public class TestApi {

    public static final String PASSWORD = "secret123";

    private final MockMvc mockMvc;
    private final ObjectMapper objectMapper;

    public TestApi(MockMvc mockMvc, ObjectMapper objectMapper) {
        this.mockMvc = mockMvc;
        this.objectMapper = objectMapper;
    }

    public record TestUser(Long id, String email, String nickname, String token, Long personalBookId) {
        public String bearer() {
            return "Bearer " + token;
        }
    }

    // ------------------------------------------------------------------ 시나리오 준비

    public TestUser signup(String nickname) throws Exception {
        String email = nickname.toLowerCase().replaceAll("[^a-z0-9]", "") + "-" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
        MvcResult result = mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("email", email, "password", PASSWORD, "nickname", nickname, "agreedToTerms", true))))
                .andExpect(status().isCreated())
                .andReturn();
        return new TestUser(longValue(result, "$.data.user.id"), email, nickname,
                read(result, "$.data.accessToken"), longValue(result, "$.data.user.personalBookId"));
    }

    /** 시간을 앞으로 보낸 테스트에서 만료된 Access Token 을 새로 받는다. */
    public TestUser relogin(TestUser user) throws Exception {
        MvcResult result = mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("email", user.email(), "password", PASSWORD))))
                .andExpect(status().isOk())
                .andReturn();
        return new TestUser(user.id(), user.email(), user.nickname(), read(result, "$.data.accessToken"), user.personalBookId());
    }

    /**
     * D-34 이전에 만들어진 "공유 가계부의 PRIVATE 거래"를 재현한다 — 이제 API 로는 새로 만들 수 없다.
     * 결제자·부담자를 작성자 본인으로 공개 거래를 만든 뒤 DB 에서 공개 범위만 PRIVATE 로 바꾼다 (기존 데이터와 같은 모양).
     */
    public Long createLegacyPrivate(JdbcTemplate jdbc, TestUser author, Long bookId, Map<String, Object> body) throws Exception {
        Map<String, Object> request = new HashMap<>(body);
        request.remove("visibility");
        request.put("payerId", author.id());
        request.put("shareType", "EQUAL");
        request.put("shares", List.of(Map.of("userId", author.id())));
        Long id = longValue(post(author, "/api/v1/books/" + bookId + "/transactions", request)
                .andExpect(status().isCreated()).andReturn(), "$.data.id");
        jdbc.update("UPDATE ledger.transactions SET visibility = 'PRIVATE' WHERE id = ?", id);
        return id;
    }

    public Long createSharedBook(TestUser owner, String name) throws Exception {
        MvcResult result = post(owner, "/api/v1/books", Map.of("name", name))
                .andExpect(status().isCreated()).andReturn();
        return longValue(result, "$.data.id");
    }

    public String createCodeInvitation(TestUser admin, Long bookId, Integer maxUses) throws Exception {
        Map<String, Object> body = maxUses == null ? Map.of("type", "CODE") : Map.of("type", "CODE", "maxUses", maxUses);
        MvcResult result = post(admin, "/api/v1/books/{bookId}/invitations", body, bookId)
                .andExpect(status().isCreated()).andReturn();
        return read(result, "$.data.code");
    }

    /** 코드 초대로 참여시켜 2인 이상 가계부를 만든다. */
    public void join(TestUser user, String code) throws Exception {
        post(user, "/api/v1/invitations/{code}/accept", null, code).andExpect(status().isOk());
    }

    public Long memberIdOf(TestUser viewer, Long bookId, Long userId) throws Exception {
        MvcResult result = get(viewer, "/api/v1/books/{bookId}/members", bookId).andReturn();
        Integer id = JsonPath.<java.util.List<Integer>>read(body(result), "$.data[?(@.userId == " + userId + ")].memberId").get(0);
        return id.longValue();
    }

    // ------------------------------------------------------------------ HTTP

    public ResultActions get(TestUser user, String url, Object... vars) throws Exception {
        return mockMvc.perform(auth(MockMvcRequestBuilders.get(url, vars), user));
    }

    public ResultActions post(TestUser user, String url, Object body, Object... vars) throws Exception {
        return mockMvc.perform(withBody(auth(MockMvcRequestBuilders.post(url, vars), user), body));
    }

    public ResultActions patch(TestUser user, String url, Object body, Object... vars) throws Exception {
        return mockMvc.perform(withBody(auth(MockMvcRequestBuilders.patch(url, vars), user), body));
    }

    public ResultActions put(TestUser user, String url, Object body, Object... vars) throws Exception {
        return mockMvc.perform(withBody(auth(MockMvcRequestBuilders.put(url, vars), user), body));
    }

    public ResultActions delete(TestUser user, String url, Object... vars) throws Exception {
        return mockMvc.perform(auth(MockMvcRequestBuilders.delete(url, vars), user));
    }

    // ------------------------------------------------------------------ JSON

    public String json(Object value) throws Exception {
        return objectMapper.writeValueAsString(value);
    }

    public static String body(MvcResult result) throws Exception {
        return result.getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    public static <T> T read(MvcResult result, String path) throws Exception {
        return JsonPath.read(body(result), path);
    }

    public static Long longValue(MvcResult result, String path) throws Exception {
        return ((Number) JsonPath.read(body(result), path)).longValue();
    }

    private static MockHttpServletRequestBuilder auth(MockHttpServletRequestBuilder builder, TestUser user) {
        return user == null ? builder : builder.header(HttpHeaders.AUTHORIZATION, user.bearer());
    }

    private MockHttpServletRequestBuilder withBody(MockHttpServletRequestBuilder builder, Object body) throws Exception {
        return body == null ? builder : builder.contentType(MediaType.APPLICATION_JSON).content(json(body));
    }
}
