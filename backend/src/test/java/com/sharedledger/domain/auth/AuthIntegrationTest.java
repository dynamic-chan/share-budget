package com.sharedledger.domain.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jayway.jsonpath.JsonPath;
import com.sharedledger.domain.book.entity.Book;
import com.sharedledger.domain.book.entity.BookMember;
import com.sharedledger.domain.book.entity.BookType;
import com.sharedledger.domain.book.entity.MemberRole;
import com.sharedledger.domain.book.entity.MemberStatus;
import com.sharedledger.domain.book.repository.BookMemberRepository;
import com.sharedledger.domain.book.repository.BookRepository;
import com.sharedledger.domain.user.entity.User;
import com.sharedledger.domain.user.repository.UserRepository;
import com.sharedledger.domain.user.repository.UserSettingRepository;
import com.sharedledger.support.IntegrationTest;
import com.sharedledger.support.MutableClock;

import jakarta.servlet.http.Cookie;

/**
 * 인증·회원 API 통합 테스트. 실제 커밋되는 흐름을 검증하기 위해 테스트 트랜잭션을 쓰지 않고
 * 테스트마다 고유한 이메일을 사용한다.
 */
@IntegrationTest
class AuthIntegrationTest {

    private static final String PASSWORD = "secret123";
    private static final String COOKIE = "sl_refresh";

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private MutableClock clock;
    @Autowired private UserRepository userRepository;
    @Autowired private UserSettingRepository userSettingRepository;
    @Autowired private BookRepository bookRepository;
    @Autowired private BookMemberRepository bookMemberRepository;

    @AfterEach
    void resetClock() {
        clock.reset();
    }

    @Nested
    @DisplayName("회원가입")
    class Signup {

        @Test
        void 가입하면_개인_가계부_관리자_구성원_설정이_만들어지고_바로_로그인된다() throws Exception {
            String email = uniqueEmail("signup");

            MvcResult result = signup(email.toUpperCase(), PASSWORD, "  새 사용자 ")
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.data.tokenType").value("Bearer"))
                    .andExpect(jsonPath("$.data.expiresIn").value(1800))
                    .andExpect(jsonPath("$.data.user.email").value(email))
                    .andExpect(jsonPath("$.data.user.nickname").value("새 사용자"))
                    .andExpect(jsonPath("$.data.user.personalBookId").isNumber())
                    .andExpect(header().string(HttpHeaders.SET_COOKIE, allOf(
                            containsString(COOKIE + "="), containsString("HttpOnly"), containsString("Secure"),
                            containsString("SameSite=Strict"), containsString("Path=/api/v1/auth"))))
                    .andReturn();

            User user = userRepository.findByEmailAndDeletedAtIsNull(email).orElseThrow();
            Book personal = bookRepository.findByOwnerIdAndTypeAndDeletedAtIsNull(user.getId(), BookType.PERSONAL).orElseThrow();
            assertThat(user.getPasswordHash()).startsWith("$2").doesNotContain(PASSWORD);
            assertThat(personal.getId()).isEqualTo(((Number) read(result, "$.data.user.personalBookId")).longValue());
            assertThat(bookMemberRepository.findByBookIdAndUserId(personal.getId(), user.getId()))
                    .get().satisfies(m -> assertThat(m.isAdmin()).isTrue());
            assertThat(userSettingRepository.findById(user.getId()))
                    .get().satisfies(s -> assertThat(s.getDefaultBookId()).isEqualTo(personal.getId()));

            mockMvc.perform(get("/api/v1/users/me").header(HttpHeaders.AUTHORIZATION, bearer(result)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.id").value(user.getId()));
        }

        @Test
        void 대소문자만_다른_같은_이메일은_중복이다() throws Exception {
            String email = uniqueEmail("dup");
            signup(email, PASSWORD, "first").andExpect(status().isCreated());

            signup(email.toUpperCase(), PASSWORD, "second")
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.error.code").value("DUPLICATE_EMAIL"));
        }

        @Test
        void 입력값이_잘못되면_필드별_오류를_돌려준다() throws Exception {
            signup("not-an-email", "short", " ")
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"))
                    .andExpect(jsonPath("$.error.fieldErrors[*].field").value(
                            org.hamcrest.Matchers.hasItems("email", "password", "nickname")));
        }

        @Test
        void 비밀번호는_영문자와_숫자를_모두_포함해야_한다() throws Exception {
            signup(uniqueEmail("weak"), "onlyletters", "nick")
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.fieldErrors[0].field").value("password"));
        }

        @Test
        void 이메일_사용_가능_여부를_확인한다() throws Exception {
            String email = uniqueEmail("avail");
            mockMvc.perform(get("/api/v1/auth/email-availability").param("email", email))
                    .andExpect(jsonPath("$.data.available").value(true));

            signup(email, PASSWORD, "nick");

            mockMvc.perform(get("/api/v1/auth/email-availability").param("email", email.toUpperCase()))
                    .andExpect(jsonPath("$.data.available").value(false));
            mockMvc.perform(get("/api/v1/auth/email-availability").param("email", "bad"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"));
        }
    }

    @Nested
    @DisplayName("로그인·Access Token")
    class Login {

        @Test
        void 올바른_비밀번호로_로그인한다() throws Exception {
            String email = uniqueEmail("login");
            signup(email, PASSWORD, "nick");

            login(email, PASSWORD)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.accessToken").isString())
                    .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString(COOKIE + "=")));
            assertThat(userRepository.findByEmailAndDeletedAtIsNull(email).orElseThrow().getLastLoginAt()).isNotNull();
        }

        @Test
        void 비밀번호가_틀리거나_없는_이메일이면_같은_오류로_응답한다() throws Exception {
            String email = uniqueEmail("wrong");
            signup(email, PASSWORD, "nick");

            login(email, "wrong123")
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.error.code").value("INVALID_CREDENTIALS"));
            login(uniqueEmail("nobody"), PASSWORD)
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.error.code").value("INVALID_CREDENTIALS"));
        }

        @Test
        void 만료된_Access_Token은_401() throws Exception {
            MvcResult session = signup(uniqueEmail("expire"), PASSWORD, "nick").andReturn();

            clock.advance(Duration.ofMinutes(31));

            mockMvc.perform(get("/api/v1/users/me").header(HttpHeaders.AUTHORIZATION, bearer(session)))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"));
        }

        @Test
        void 위조된_토큰은_401() throws Exception {
            mockMvc.perform(get("/api/v1/users/me").header(HttpHeaders.AUTHORIZATION, "Bearer abc.def.ghi"))
                    .andExpect(status().isUnauthorized());
        }
    }

    @Nested
    @DisplayName("Refresh Token 회전")
    class Refresh {

        @Test
        void 재발급하면_새_Refresh_쿠키와_사용_가능한_Access_Token을_준다() throws Exception {
            Cookie first = refreshCookie(signup(uniqueEmail("rotate"), PASSWORD, "nick").andReturn());

            MvcResult rotated = refresh(first).andExpect(status().isOk()).andReturn();

            Cookie second = refreshCookie(rotated);
            assertThat(second.getValue()).isNotBlank().isNotEqualTo(first.getValue());
            mockMvc.perform(get("/api/v1/users/me").header(HttpHeaders.AUTHORIZATION, bearer(rotated)))
                    .andExpect(status().isOk());
        }

        @Test
        void 유예시간_안의_재사용은_거절만_하고_새_토큰은_유지한다() throws Exception {
            Cookie first = refreshCookie(signup(uniqueEmail("grace"), PASSWORD, "nick").andReturn());
            Cookie second = refreshCookie(refresh(first).andReturn());

            // 다른 탭이 방금 회전시킨 상황: 거절하되 브라우저의 새 쿠키를 지우지 않는다
            refresh(first)
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.error.code").value("REFRESH_TOKEN_ROTATED"))
                    .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE));

            refresh(second).andExpect(status().isOk());
        }

        @Test
        void 무효한_Refresh_Token으로_실패하면_쿠키를_삭제한다() throws Exception {
            refresh(new Cookie(COOKIE, "unknown-token"))
                    .andExpect(jsonPath("$.error.code").value("INVALID_REFRESH_TOKEN"))
                    .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("Max-Age=0")));
        }

        @Test
        void 유예시간이_지난_재사용은_탈취로_보고_같은_계열_토큰을_모두_폐기한다() throws Exception {
            Cookie first = refreshCookie(signup(uniqueEmail("theft"), PASSWORD, "nick").andReturn());
            Cookie second = refreshCookie(refresh(first).andReturn());

            clock.advance(Duration.ofMinutes(1));
            refresh(first).andExpect(status().isUnauthorized());

            refresh(second)
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.error.code").value("INVALID_REFRESH_TOKEN"));
        }

        @Test
        void 쿠키가_없거나_모르는_값이면_401() throws Exception {
            mockMvc.perform(post("/api/v1/auth/refresh")).andExpect(status().isUnauthorized());
            refresh(new Cookie(COOKIE, "unknown-token")).andExpect(status().isUnauthorized());
        }

        @Test
        void 만료된_Refresh_Token은_401() throws Exception {
            Cookie cookie = refreshCookie(signup(uniqueEmail("rt-expire"), PASSWORD, "nick").andReturn());

            clock.advance(Duration.ofDays(15));

            refresh(cookie).andExpect(status().isUnauthorized());
        }

        @Test
        void 로그아웃하면_Refresh_Token이_폐기되고_쿠키가_삭제된다() throws Exception {
            Cookie cookie = refreshCookie(signup(uniqueEmail("logout"), PASSWORD, "nick").andReturn());

            mockMvc.perform(post("/api/v1/auth/logout").cookie(cookie))
                    .andExpect(status().isOk())
                    .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("Max-Age=0")));

            refresh(cookie).andExpect(status().isUnauthorized());
        }

        @Test
        void 로그아웃한_토큰은_유예시간_안이라도_재시도_대상이_아니다() throws Exception {
            Cookie cookie = refreshCookie(signup(uniqueEmail("logout-grace"), PASSWORD, "nick").andReturn());
            mockMvc.perform(post("/api/v1/auth/logout").cookie(cookie)).andExpect(status().isOk());

            refresh(cookie).andExpect(jsonPath("$.error.code").value("INVALID_REFRESH_TOKEN"));
        }
    }

    @Nested
    @DisplayName("내 정보·비밀번호")
    class Me {

        @Test
        void 인증_없이는_내_정보를_볼_수_없다() throws Exception {
            mockMvc.perform(get("/api/v1/users/me")).andExpect(status().isUnauthorized());
        }

        @Test
        void 닉네임과_설정을_변경한다() throws Exception {
            String token = bearer(signup(uniqueEmail("profile"), PASSWORD, "before").andReturn());

            mockMvc.perform(patch("/api/v1/users/me").header(HttpHeaders.AUTHORIZATION, token)
                            .contentType(MediaType.APPLICATION_JSON).content(json(Map.of("nickname", "after"))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.nickname").value("after"));

            mockMvc.perform(patch("/api/v1/users/me/settings").header(HttpHeaders.AUTHORIZATION, token)
                            .contentType(MediaType.APPLICATION_JSON).content(json(Map.of(
                                    "weekStartDay", 1, "theme", "DARK", "notifyNewTransaction", false,
                                    "notifyBudgetExceeded", true, "notifySettlement", true))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.weekStartDay").value(1))
                    .andExpect(jsonPath("$.data.theme").value("DARK"));
        }

        @Test
        void 비밀번호를_바꾸면_기존_세션은_끊기고_새_비밀번호로만_로그인된다() throws Exception {
            String email = uniqueEmail("pw");
            MvcResult session = signup(email, PASSWORD, "nick").andReturn();
            Cookie oldCookie = refreshCookie(session);

            changePassword(bearer(session), "wrong999", "newpass456")
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.code").value("PASSWORD_MISMATCH"));
            changePassword(bearer(session), PASSWORD, PASSWORD)
                    .andExpect(jsonPath("$.error.code").value("SAME_AS_CURRENT_PASSWORD"));

            MvcResult changed = changePassword(bearer(session), PASSWORD, "newpass456")
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.accessToken").isString())
                    .andReturn();

            refresh(oldCookie).andExpect(status().isUnauthorized());
            refresh(refreshCookie(changed)).andExpect(status().isOk());
            login(email, PASSWORD).andExpect(status().isUnauthorized());
            login(email, "newpass456").andExpect(status().isOk());
        }
    }

    @Nested
    @DisplayName("회원 탈퇴 (D-13)")
    class Withdraw {

        @Test
        void 탈퇴하면_로그인과_토큰이_무효가_되고_개인_가계부가_삭제되며_같은_이메일로_재가입할_수_있다() throws Exception {
            String email = uniqueEmail("bye");
            MvcResult session = signup(email, PASSWORD, "nick").andReturn();
            long personalBookId = ((Number) read(session, "$.data.user.personalBookId")).longValue();

            withdraw(bearer(session), "wrong999").andExpect(jsonPath("$.error.code").value("PASSWORD_MISMATCH"));
            withdraw(bearer(session), PASSWORD)
                    .andExpect(status().isOk())
                    .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("Max-Age=0")));

            mockMvc.perform(get("/api/v1/users/me").header(HttpHeaders.AUTHORIZATION, bearer(session)))
                    .andExpect(status().isUnauthorized());
            refresh(refreshCookie(session)).andExpect(status().isUnauthorized());
            login(email, PASSWORD).andExpect(status().isUnauthorized());
            assertThat(bookRepository.findById(personalBookId).orElseThrow().isDeleted()).isTrue();

            signup(email, PASSWORD, "again").andExpect(status().isCreated());
        }

        @Test
        void 다른_구성원이_있는_공유_가계부의_유일한_관리자는_위임_전까지_탈퇴할_수_없다() throws Exception {
            MvcResult adminSession = signup(uniqueEmail("admin"), PASSWORD, "admin").andReturn();
            MvcResult memberSession = signup(uniqueEmail("member"), PASSWORD, "member").andReturn();
            User admin = userRepository.findById(userId(adminSession)).orElseThrow();
            User member = userRepository.findById(userId(memberSession)).orElseThrow();
            Book shared = bookRepository.save(Book.shared(admin, "우리집 생활비", null, null));
            bookMemberRepository.save(BookMember.owner(shared, admin, Instant.now()));
            bookMemberRepository.save(BookMember.invited(shared, member, null, Instant.now()));

            withdraw(bearer(adminSession), PASSWORD)
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.error.code").value("ADMIN_TRANSFER_REQUIRED"))
                    .andExpect(jsonPath("$.error.message").value(containsString("우리집 생활비")));

            // 일반 구성원은 탈퇴 가능 → 가계부에서 나감, 가계부는 유지
            withdraw(bearer(memberSession), PASSWORD).andExpect(status().isOk());
            assertThat(bookMemberRepository.findByBookIdAndUserId(shared.getId(), member.getId()))
                    .get().extracting(BookMember::getStatus).isEqualTo(MemberStatus.LEFT);
            assertThat(bookRepository.findById(shared.getId()).orElseThrow().isDeleted()).isFalse();

            // 혼자 남은 관리자는 탈퇴 가능 → 공유 가계부도 삭제
            withdraw(bearer(adminSession), PASSWORD).andExpect(status().isOk());
            assertThat(bookRepository.findById(shared.getId()).orElseThrow().isDeleted()).isTrue();
            assertThat(bookMemberRepository.countByBookIdAndStatusAndRole(shared.getId(), MemberStatus.ACTIVE, MemberRole.ADMIN))
                    .isZero();
        }
    }

    @Test
    void 인증_관련_공개_API_목록이_문서와_일치한다() throws Exception {
        // signup/login/refresh/logout/email-availability 는 토큰 없이 호출 가능해야 한다
        mockMvc.perform(post("/api/v1/auth/logout")).andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/users/me/settings")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/auth/email-availability").param("email", uniqueEmail("pub")))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.fieldErrors[*].field").value(containsInAnyOrder("email", "password")));
    }

    // ------------------------------------------------------------------ helpers

    private ResultActions signup(String email, String password, String nickname) throws Exception {
        return mockMvc.perform(post("/api/v1/auth/signup").contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("email", email, "password", password, "nickname", nickname, "agreedToTerms", true, "atLeast14", true))));
    }

    private ResultActions login(String email, String password) throws Exception {
        return mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("email", email, "password", password))));
    }

    private ResultActions refresh(Cookie cookie) throws Exception {
        return mockMvc.perform(post("/api/v1/auth/refresh").cookie(cookie));
    }

    private ResultActions changePassword(String bearer, String current, String next) throws Exception {
        return mockMvc.perform(patch("/api/v1/users/me/password").header(HttpHeaders.AUTHORIZATION, bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(Map.of("currentPassword", current, "newPassword", next))));
    }

    private ResultActions withdraw(String bearer, String password) throws Exception {
        return mockMvc.perform(delete("/api/v1/users/me").header(HttpHeaders.AUTHORIZATION, bearer)
                .contentType(MediaType.APPLICATION_JSON).content(json(Map.of("password", password))));
    }

    private static String uniqueEmail(String prefix) {
        return prefix + "-" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
    }

    private String json(Object value) throws Exception {
        return objectMapper.writeValueAsString(value);
    }

    private static Object read(MvcResult result, String path) throws Exception {
        return JsonPath.read(result.getResponse().getContentAsString(StandardCharsets.UTF_8), path);
    }

    private static String bearer(MvcResult result) throws Exception {
        return "Bearer " + read(result, "$.data.accessToken");
    }

    private static Long userId(MvcResult result) throws Exception {
        return ((Number) read(result, "$.data.user.id")).longValue();
    }

    private static Cookie refreshCookie(MvcResult result) {
        Cookie cookie = result.getResponse().getCookie(COOKIE);
        assertThat(cookie).as("refresh cookie").isNotNull();
        return new Cookie(COOKIE, cookie.getValue());
    }
}
