package com.sharedledger.domain.invitation;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sharedledger.support.IntegrationTest;
import com.sharedledger.support.MutableClock;
import com.sharedledger.support.TestApi;
import com.sharedledger.support.TestApi.TestUser;

/** 초대 (D-12): 코드·링크 초대와 사용자 지정 초대의 수락·거절·회수·만료·소진 */
@IntegrationTest
class InvitationIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private MutableClock clock;

    private TestApi api;
    private TestUser admin;
    private TestUser guest;
    private Long bookId;

    @BeforeEach
    void setUp() throws Exception {
        api = new TestApi(mockMvc, objectMapper);
        admin = api.signup("Admin");
        guest = api.signup("Guest");
        bookId = api.createSharedBook(admin, "여행 경비");
    }

    @AfterEach
    void resetClock() {
        clock.reset();
    }

    @Nested
    @DisplayName("코드·링크 초대")
    class CodeInvitation {

        @Test
        void 미리보기_후_수락하면_일반_구성원으로_참여한다() throws Exception {
            String code = api.createCodeInvitation(admin, bookId, null);

            api.get(guest, "/api/v1/invitations/{code}", code)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.bookName").value("여행 경비"))
                    .andExpect(jsonPath("$.data.inviterNickname").value("Admin"))
                    .andExpect(jsonPath("$.data.memberCount").value(1))
                    .andExpect(jsonPath("$.data.alreadyMember").value(false));

            api.post(guest, "/api/v1/invitations/{code}/accept", null, code)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.id").value(bookId))
                    .andExpect(jsonPath("$.data.myRole").value("MEMBER"))
                    .andExpect(jsonPath("$.data.memberCount").value(2));
        }

        @Test
        void 코드는_대소문자와_하이픈_공백을_무시한다() throws Exception {
            String code = api.createCodeInvitation(admin, bookId, null);
            String typed = code.substring(0, 5).toLowerCase() + "-" + code.substring(5).toLowerCase();

            api.post(guest, "/api/v1/invitations/{code}/accept", null, typed).andExpect(status().isOk());
        }

        @Test
        void 이미_참여_중이면_수락할_수_없다() throws Exception {
            String code = api.createCodeInvitation(admin, bookId, null);

            api.get(admin, "/api/v1/invitations/{code}", code).andExpect(jsonPath("$.data.alreadyMember").value(true));
            api.post(admin, "/api/v1/invitations/{code}/accept", null, code)
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.error.code").value("ALREADY_MEMBER"));
        }

        @Test
        void 최대_사용_횟수를_넘으면_410() throws Exception {
            String code = api.createCodeInvitation(admin, bookId, 1);
            api.join(guest, code);
            TestUser late = api.signup("Late");

            api.post(late, "/api/v1/invitations/{code}/accept", null, code)
                    .andExpect(status().isGone())
                    .andExpect(jsonPath("$.error.code").value("INVITATION_EXPIRED"));
        }

        @Test
        void 유효기간이_지나면_410이고_관리자_목록에서도_사라진다() throws Exception {
            MvcResult created = api.post(admin, "/api/v1/books/{id}/invitations",
                    Map.of("type", "CODE", "expiresInDays", 1), bookId).andReturn();
            String code = TestApi.read(created, "$.data.code");

            clock.advance(Duration.ofDays(1).plusMinutes(1));
            TestUser guestNow = api.relogin(guest);   // Access Token(30분)도 함께 만료되므로 다시 로그인
            TestUser adminNow = api.relogin(admin);

            api.get(guestNow, "/api/v1/invitations/{code}", code).andExpect(status().isGone());
            api.post(guestNow, "/api/v1/invitations/{code}/accept", null, code).andExpect(status().isGone());
            api.get(adminNow, "/api/v1/books/{id}/invitations", bookId).andExpect(jsonPath("$.data", hasSize(0)));
        }

        @Test
        void 회수한_초대는_쓸_수_없다() throws Exception {
            MvcResult created = api.post(admin, "/api/v1/books/{id}/invitations", Map.of("type", "CODE"), bookId).andReturn();
            Long invitationId = TestApi.longValue(created, "$.data.id");
            String code = TestApi.read(created, "$.data.code");
            api.get(admin, "/api/v1/books/{id}/invitations", bookId).andExpect(jsonPath("$.data", hasSize(1)));

            api.delete(admin, "/api/v1/books/{id}/invitations/{iid}", bookId, invitationId).andExpect(status().isOk());

            api.get(admin, "/api/v1/books/{id}/invitations", bookId).andExpect(jsonPath("$.data", hasSize(0)));
            api.post(guest, "/api/v1/invitations/{code}/accept", null, code).andExpect(status().isGone());
        }

        @Test
        void 없는_코드는_404이고_코드_초대는_거절할_수_없다() throws Exception {
            api.get(guest, "/api/v1/invitations/{code}", "NOPE234567").andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.error.code").value("INVITATION_NOT_FOUND"));

            String code = api.createCodeInvitation(admin, bookId, null);
            api.post(guest, "/api/v1/invitations/{code}/decline", null, code).andExpect(status().isBadRequest());
        }
    }

    @Nested
    @DisplayName("사용자 지정 초대")
    class UserInvitation {

        @Test
        void 지정한_사용자만_보고_수락할_수_있으며_받은_초대_목록에_나온다() throws Exception {
            TestUser stranger = api.signup("Stranger");
            String code = inviteByEmail(guest.email().toUpperCase());

            api.get(guest, "/api/v1/users/me/invitations")
                    .andExpect(jsonPath("$.data", hasSize(1)))
                    .andExpect(jsonPath("$.data[0].bookName").value("여행 경비"))
                    .andExpect(jsonPath("$.data[0].code").value(code));

            api.get(stranger, "/api/v1/invitations/{code}", code).andExpect(status().isNotFound());
            api.post(stranger, "/api/v1/invitations/{code}/accept", null, code).andExpect(status().isNotFound());

            api.post(guest, "/api/v1/invitations/{code}/accept", null, code).andExpect(status().isOk());
            api.get(guest, "/api/v1/users/me/invitations").andExpect(jsonPath("$.data", hasSize(0)));
            api.post(guest, "/api/v1/invitations/{code}/accept", null, code).andExpect(status().isGone());
        }

        @Test
        void 거절하면_다시_수락할_수_없다() throws Exception {
            String code = inviteByEmail(guest.email());

            api.post(guest, "/api/v1/invitations/{code}/decline", null, code).andExpect(status().isOk());

            api.post(guest, "/api/v1/invitations/{code}/accept", null, code).andExpect(status().isGone());
            api.get(guest, "/api/v1/users/me/invitations").andExpect(jsonPath("$.data", hasSize(0)));
        }

        @Test
        void 이메일_지정_초대는_한_사람당_시간당_20번까지만_시도할_수_있다() throws Exception {
            // 없는 이메일로 가입 여부를 대량으로 알아내지 못하게 실패한 시도도 센다
            for (int i = 0; i < 20; i++) {
                api.post(admin, "/api/v1/books/{id}/invitations", Map.of("type", "USER", "email", "probe" + i + "@example.com"), bookId)
                        .andExpect(status().isNotFound());
            }
            api.post(admin, "/api/v1/books/{id}/invitations", Map.of("type", "USER", "email", guest.email()), bookId)
                    .andExpect(status().isTooManyRequests())
                    .andExpect(jsonPath("$.error.code").value("TOO_MANY_REQUESTS"));
            // 코드 초대는 영향 없음
            api.createCodeInvitation(admin, bookId, null);

            clock.advance(Duration.ofHours(1).plusSeconds(1));
            TestUser later = api.relogin(admin);   // 접근 토큰(30분)이 만료됐으므로 다시 로그인
            api.post(later, "/api/v1/books/{id}/invitations", Map.of("type", "USER", "email", guest.email()), bookId)
                    .andExpect(status().isCreated());
        }

        @Test
        void 미가입_이메일_이미_구성원_중복_초대_이메일_누락은_거절한다() throws Exception {
            api.post(admin, "/api/v1/books/{id}/invitations", Map.of("type", "USER", "email", "nobody-x@example.com"), bookId)
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.error.code").value("INVITEE_NOT_FOUND"));
            api.post(admin, "/api/v1/books/{id}/invitations", Map.of("type", "USER", "email", admin.email()), bookId)
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.error.code").value("ALREADY_MEMBER"));
            api.post(admin, "/api/v1/books/{id}/invitations", Map.of("type", "USER"), bookId)
                    .andExpect(status().isBadRequest());

            inviteByEmail(guest.email());
            api.post(admin, "/api/v1/books/{id}/invitations", Map.of("type", "USER", "email", guest.email()), bookId)
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.error.code").value("ALREADY_INVITED"));
        }

        private String inviteByEmail(String email) throws Exception {
            MvcResult result = api.post(admin, "/api/v1/books/{id}/invitations", Map.of("type", "USER", "email", email), bookId)
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.data.type").value("USER"))
                    .andExpect(jsonPath("$.data.inviteeNickname").value("Guest"))
                    .andReturn();
            return TestApi.read(result, "$.data.code");
        }
    }
}
