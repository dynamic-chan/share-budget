package com.sharedledger.global;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import com.sharedledger.global.security.AuthUser;
import com.sharedledger.support.IntegrationTest;

/** 공통 응답 형식, 예외 매핑, 보안 기본 정책, CORS 계약 검증 */
@IntegrationTest
class ApiContractTest {

    @Autowired
    private MockMvc mockMvc;

    @Nested
    @DisplayName("공개 API")
    class PublicApi {

        @Test
        void ping은_인증없이_공통_성공형식으로_응답한다() throws Exception {
            mockMvc.perform(get("/api/v1/system/ping"))
                    .andExpect(status().isOk())
                    .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                    .andExpect(jsonPath("$.success").value(true))
                    .andExpect(jsonPath("$.data.status").value("ok"))
                    .andExpect(jsonPath("$.data.serverTime").isString())
                    .andExpect(jsonPath("$.error").doesNotExist());
        }

        @Test
        void actuator_health는_공개된다() throws Exception {
            mockMvc.perform(get("/actuator/health"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("UP"));
        }
    }

    @Nested
    @DisplayName("인증·권한")
    class Security {

        @Test
        void 인증없이_보호된_API를_호출하면_401_공통실패형식() throws Exception {
            mockMvc.perform(get("/api/v1/books"))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.success").value(false))
                    .andExpect(jsonPath("$.data").doesNotExist())
                    .andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"));
        }

        @Test
        void 존재하지_않는_경로도_인증없이는_401로_경로존재를_노출하지_않는다() throws Exception {
            mockMvc.perform(get("/api/v1/does-not-exist"))
                    .andExpect(status().isUnauthorized());
        }

        @Test
        @WithMockUser(authorities = {"ROLE_USER", AuthUser.EMAIL_VERIFIED_AUTHORITY})
        void 인증된_사용자의_없는_경로는_404() throws Exception {
            mockMvc.perform(get("/api/v1/does-not-exist"))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.error.code").value("NOT_FOUND"));
        }
    }

    @Nested
    @DisplayName("예외 처리")
    @WithMockUser(authorities = {"ROLE_USER", AuthUser.EMAIL_VERIFIED_AUTHORITY})
    class ExceptionHandling {

        @Test
        void 입력검증_실패는_400과_필드오류목록() throws Exception {
            mockMvc.perform(post("/api/v1/test-support/validate")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"name\":\"\",\"email\":\"not-an-email\"}"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.success").value(false))
                    .andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"))
                    .andExpect(jsonPath("$.error.fieldErrors[*].field").value(containsInAnyOrder("name", "email")));
        }

        @Test
        void 잘못된_JSON은_400_INVALID_REQUEST() throws Exception {
            mockMvc.perform(post("/api/v1/test-support/validate")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{broken"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.code").value("INVALID_REQUEST"));
        }

        @Test
        void BusinessException은_ErrorCode의_HTTP상태로_변환된다() throws Exception {
            mockMvc.perform(get("/api/v1/test-support/business-error"))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
        }

        @Test
        void 예상치못한_예외는_500이며_내부메시지를_노출하지_않는다() throws Exception {
            mockMvc.perform(get("/api/v1/test-support/unexpected-error"))
                    .andExpect(status().isInternalServerError())
                    .andExpect(jsonPath("$.error.code").value("INTERNAL_ERROR"))
                    .andExpect(content().string(not(containsString("internal detail"))));
        }

        @Test
        void 지원하지_않는_메서드는_405() throws Exception {
            mockMvc.perform(post("/api/v1/system/ping"))
                    .andExpect(status().isMethodNotAllowed())
                    .andExpect(jsonPath("$.error.code").value("METHOD_NOT_ALLOWED"));
        }
    }

    @Nested
    @DisplayName("CORS")
    class Cors {

        @Test
        void 허용된_Origin의_preflight는_자격증명과_함께_허용된다() throws Exception {
            mockMvc.perform(options("/api/v1/system/ping")
                            .header(HttpHeaders.ORIGIN, "http://localhost:5173")
                            .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET"))
                    .andExpect(status().isOk())
                    .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "http://localhost:5173"))
                    .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_CREDENTIALS, "true"));
        }

        @Test
        void 허용되지_않은_Origin은_거부된다() throws Exception {
            mockMvc.perform(options("/api/v1/system/ping")
                            .header(HttpHeaders.ORIGIN, "https://evil.example.com")
                            .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET"))
                    .andExpect(status().isForbidden());
        }
    }
}
