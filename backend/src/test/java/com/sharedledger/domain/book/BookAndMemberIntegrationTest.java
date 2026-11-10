package com.sharedledger.domain.book;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sharedledger.domain.book.entity.MemberStatus;
import com.sharedledger.domain.book.repository.BookMemberRepository;
import com.sharedledger.support.IntegrationTest;
import com.sharedledger.support.TestApi;
import com.sharedledger.support.TestApi.TestUser;

/** 가계부·구성원 API: 권한 검증(404/403), 개인 가계부 제한, 마지막 관리자 보호, 나가기·제외·재참여 */
@IntegrationTest
class BookAndMemberIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private BookMemberRepository bookMemberRepository;

    private TestApi api;
    private TestUser admin;
    private TestUser member;
    private TestUser outsider;
    private Long bookId;

    @BeforeEach
    void setUp() throws Exception {
        api = new TestApi(mockMvc, objectMapper);
        admin = api.signup("Admin");
        member = api.signup("Member");
        outsider = api.signup("Outsider");
        bookId = api.createSharedBook(admin, "우리집 생활비");
        api.join(member, api.createCodeInvitation(admin, bookId, null));
    }

    @Nested
    @DisplayName("가계부")
    class Books {

        @Test
        void 공유_가계부를_만들면_생성자가_관리자이고_목록에서_개인_가계부_다음에_나온다() throws Exception {
            api.get(admin, "/api/v1/books")
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data[0].type").value("PERSONAL"))
                    .andExpect(jsonPath("$.data[0].id").value(admin.personalBookId()))
                    .andExpect(jsonPath("$.data[1].id").value(bookId))
                    .andExpect(jsonPath("$.data[1].type").value("SHARED"))
                    .andExpect(jsonPath("$.data[1].myRole").value("ADMIN"))
                    .andExpect(jsonPath("$.data[1].memberCount").value(2));
            api.get(member, "/api/v1/books/{id}", bookId)
                    .andExpect(jsonPath("$.data.myRole").value("MEMBER"));
        }

        @Test
        void 입력값을_검증한다() throws Exception {
            api.post(admin, "/api/v1/books", Map.of("name", " ", "color", "red"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.fieldErrors[*].field").value(hasItems("name", "color")));
        }

        @Test
        void 구성원이_아니면_가계부와_하위_API_모두_404로_존재를_숨긴다() throws Exception {
            api.get(outsider, "/api/v1/books/{id}", bookId)
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.error.code").value("BOOK_NOT_FOUND"));
            api.get(outsider, "/api/v1/books/{id}/members", bookId).andExpect(status().isNotFound());
            api.patch(outsider, "/api/v1/books/{id}", Map.of("name", "탈취"), bookId).andExpect(status().isNotFound());
            api.post(outsider, "/api/v1/books/{id}/invitations", Map.of("type", "CODE"), bookId).andExpect(status().isNotFound());
            api.get(outsider, "/api/v1/books/{id}", 999_999_999L).andExpect(status().isNotFound());
        }

        @Test
        void 일반_구성원은_가계부_수정_삭제_초대_권한변경을_할_수_없다() throws Exception {
            Long adminMemberId = api.memberIdOf(member, bookId, admin.id());

            api.patch(member, "/api/v1/books/{id}", Map.of("name", "변경"), bookId)
                    .andExpect(status().isForbidden()).andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
            api.delete(member, "/api/v1/books/{id}", bookId).andExpect(status().isForbidden());
            api.post(member, "/api/v1/books/{id}/invitations", Map.of("type", "CODE"), bookId).andExpect(status().isForbidden());
            api.get(member, "/api/v1/books/{id}/invitations", bookId).andExpect(status().isForbidden());
            api.patch(member, "/api/v1/books/{id}/members/{mid}/role", Map.of("role", "MEMBER"), bookId, adminMemberId)
                    .andExpect(status().isForbidden());
            api.delete(member, "/api/v1/books/{id}/members/{mid}", bookId, adminMemberId).andExpect(status().isForbidden());
        }

        @Test
        void 관리자는_가계부_이름과_색상을_바꾼다() throws Exception {
            api.patch(admin, "/api/v1/books/{id}", Map.of("name", "  새 이름 ", "color", "#0c7364"), bookId)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.name").value("새 이름"))
                    .andExpect(jsonPath("$.data.color").value("#0C7364"));
        }

        @Test
        void 개인_가계부는_초대_나가기_삭제가_불가하지만_이름은_바꿀_수_있다() throws Exception {
            Long personal = admin.personalBookId();
            api.post(admin, "/api/v1/books/{id}/invitations", Map.of("type", "CODE"), personal)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.code").value("PERSONAL_BOOK_RESTRICTED"));
            api.delete(admin, "/api/v1/books/{id}/members/me", personal)
                    .andExpect(jsonPath("$.error.code").value("PERSONAL_BOOK_RESTRICTED"));
            api.delete(admin, "/api/v1/books/{id}", personal)
                    .andExpect(jsonPath("$.error.code").value("PERSONAL_BOOK_RESTRICTED"));
            api.patch(admin, "/api/v1/books/{id}", Map.of("name", "나의 지갑"), personal)
                    .andExpect(status().isOk());
        }

        @Test
        void 가계부를_삭제하면_모든_구성원이_접근할_수_없고_남은_초대도_무효가_된다() throws Exception {
            String code = api.createCodeInvitation(admin, bookId, null);

            api.delete(admin, "/api/v1/books/{id}", bookId).andExpect(status().isOk());

            api.get(admin, "/api/v1/books/{id}", bookId).andExpect(status().isNotFound());
            api.get(member, "/api/v1/books/{id}", bookId).andExpect(status().isNotFound());
            api.get(member, "/api/v1/books")
                    .andExpect(jsonPath("$.data[*].id").value(not(hasItems(bookId.intValue()))));
            api.get(outsider, "/api/v1/invitations/{code}", code).andExpect(status().isGone());
        }
    }

    @Nested
    @DisplayName("구성원")
    class Members {

        @Test
        void 구성원_목록은_관리자가_먼저이고_이메일은_노출하지_않는다() throws Exception {
            api.get(member, "/api/v1/books/{id}/members", bookId)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.length()").value(2))
                    .andExpect(jsonPath("$.data[0].nickname").value("Admin"))
                    .andExpect(jsonPath("$.data[0].role").value("ADMIN"))
                    .andExpect(jsonPath("$.data[0].me").value(false))
                    .andExpect(jsonPath("$.data[1].me").value(true))
                    .andExpect(jsonPath("$.data[0].email").doesNotExist());
        }

        @Test
        void 마지막_관리자는_강등할_수_없고_다른_관리자가_생기면_가능하다() throws Exception {
            Long adminMemberId = api.memberIdOf(admin, bookId, admin.id());
            Long memberMemberId = api.memberIdOf(admin, bookId, member.id());

            api.patch(admin, "/api/v1/books/{id}/members/{mid}/role", Map.of("role", "MEMBER"), bookId, adminMemberId)
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.error.code").value("LAST_ADMIN"));

            api.patch(admin, "/api/v1/books/{id}/members/{mid}/role", Map.of("role", "ADMIN"), bookId, memberMemberId)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.role").value("ADMIN"));
            api.patch(admin, "/api/v1/books/{id}/members/{mid}/role", Map.of("role", "MEMBER"), bookId, adminMemberId)
                    .andExpect(status().isOk());
            api.get(admin, "/api/v1/books/{id}", bookId).andExpect(jsonPath("$.data.myRole").value("MEMBER"));
        }

        @Test
        void 마지막_관리자는_다른_구성원이_있으면_나갈_수_없고_위임_후_나갈_수_있다() throws Exception {
            api.delete(admin, "/api/v1/books/{id}/members/me", bookId)
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.error.code").value("LAST_ADMIN"));

            Long memberMemberId = api.memberIdOf(admin, bookId, member.id());
            api.patch(admin, "/api/v1/books/{id}/members/{mid}/role", Map.of("role", "ADMIN"), bookId, memberMemberId);
            api.delete(admin, "/api/v1/books/{id}/members/me", bookId).andExpect(status().isOk());

            api.get(admin, "/api/v1/books/{id}", bookId).andExpect(status().isNotFound());
            api.get(member, "/api/v1/books/{id}", bookId)
                    .andExpect(jsonPath("$.data.memberCount").value(1));
        }

        @Test
        void 나간_구성원은_접근할_수_없고_다시_초대받으면_같은_행으로_재참여한다() throws Exception {
            Long originalMemberId = api.memberIdOf(admin, bookId, member.id());

            api.delete(member, "/api/v1/books/{id}/members/me", bookId).andExpect(status().isOk());
            api.get(member, "/api/v1/books/{id}", bookId).andExpect(status().isNotFound());
            assertThat(bookMemberRepository.findById(originalMemberId).orElseThrow().getStatus()).isEqualTo(MemberStatus.LEFT);

            api.join(member, api.createCodeInvitation(admin, bookId, null));

            assertThat(api.memberIdOf(admin, bookId, member.id())).isEqualTo(originalMemberId);
            api.get(member, "/api/v1/books/{id}", bookId).andExpect(jsonPath("$.data.myRole").value("MEMBER"));
        }

        @Test
        void 관리자는_구성원을_제외할_수_있지만_자기_자신은_제외할_수_없다() throws Exception {
            Long adminMemberId = api.memberIdOf(admin, bookId, admin.id());
            Long memberMemberId = api.memberIdOf(admin, bookId, member.id());

            api.delete(admin, "/api/v1/books/{id}/members/{mid}", bookId, adminMemberId)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.code").value("CANNOT_TARGET_SELF"));

            api.delete(admin, "/api/v1/books/{id}/members/{mid}", bookId, memberMemberId).andExpect(status().isOk());

            api.get(member, "/api/v1/books/{id}", bookId).andExpect(status().isNotFound());
            assertThat(bookMemberRepository.findById(memberMemberId).orElseThrow().getStatus()).isEqualTo(MemberStatus.REMOVED);
            api.delete(admin, "/api/v1/books/{id}/members/{mid}", bookId, memberMemberId)
                    .andExpect(jsonPath("$.error.code").value("MEMBER_NOT_FOUND"));
        }

        @Test
        void 다른_가계부의_구성원_id로는_조작할_수_없다() throws Exception {
            Long otherBook = api.createSharedBook(outsider, "남의 가계부");
            Long outsiderMemberId = api.memberIdOf(outsider, otherBook, outsider.id());

            api.delete(admin, "/api/v1/books/{id}/members/{mid}", bookId, outsiderMemberId)
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.error.code").value("MEMBER_NOT_FOUND"));
        }

        @Test
        void 마지막_구성원이_나가면_가계부가_삭제된다() throws Exception {
            Long solo = api.createSharedBook(outsider, "혼자 쓰는 가계부");

            api.delete(outsider, "/api/v1/books/{id}/members/me", solo).andExpect(status().isOk());

            api.get(outsider, "/api/v1/books")
                    .andExpect(jsonPath("$.data.length()").value(1))
                    .andExpect(jsonPath("$.data[0].type").value("PERSONAL"));
        }
    }
}
