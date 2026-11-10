package com.sharedledger.domain.invitation.dto;

import java.time.Instant;

import com.sharedledger.domain.book.entity.Book;
import com.sharedledger.domain.invitation.entity.BookInvitation;
import com.sharedledger.domain.invitation.entity.InviteType;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** 초대 요청·응답 DTO 모음 (D-12) */
public final class InvitationDtos {

    private InvitationDtos() {
    }

    /**
     * @param email         USER 초대 대상 (USER 일 때 필수)
     * @param maxUses       CODE 초대 최대 사용 횟수 (없으면 무제한)
     * @param expiresInDays 유효 기간(일), 기본 7
     */
    public record CreateRequest(
            @NotNull(message = "초대 방식을 선택해 주세요.") InviteType type,
            @Email(message = "이메일 형식이 올바르지 않습니다.") @Size(max = 255) String email,
            @Min(value = 1, message = "사용 횟수는 1 이상이어야 합니다.") @Max(value = 100, message = "사용 횟수는 100 이하여야 합니다.") Integer maxUses,
            @Min(value = 1, message = "유효 기간은 1일 이상이어야 합니다.") @Max(value = 30, message = "유효 기간은 30일 이하여야 합니다.") Integer expiresInDays
    ) {
    }

    /** 관리자가 보는 발급한 초대 */
    public record InvitationResponse(
            Long id, InviteType type, String code, String inviteeNickname, String inviteeEmail,
            Integer maxUses, int usedCount, Instant expiresAt, Instant createdAt
    ) {
        public static InvitationResponse from(BookInvitation i) {
            return new InvitationResponse(i.getId(), i.getInviteType(), i.getCode(),
                    i.getInviteeUser() == null ? null : i.getInviteeUser().getNickname(),
                    i.getInviteeUser() == null ? null : i.getInviteeUser().getEmail(),
                    i.getMaxUses(), i.getUsedCount(), i.getExpiresAt(), i.getCreatedAt());
        }
    }

    /** 초대 링크를 연 사람이 보는 미리보기 */
    public record PreviewResponse(
            String code, InviteType type, Long bookId, String bookName, String bookColor,
            String inviterNickname, long memberCount, Instant expiresAt, boolean alreadyMember
    ) {
        public static PreviewResponse of(BookInvitation i, long memberCount, boolean alreadyMember) {
            Book book = i.getBook();
            return new PreviewResponse(i.getCode(), i.getInviteType(), book.getId(), book.getName(), book.getColor(),
                    i.getInviter().getNickname(), memberCount, i.getExpiresAt(), alreadyMember);
        }
    }

    /** 내가 받은 초대 */
    public record ReceivedResponse(Long id, String code, Long bookId, String bookName, String inviterNickname, Instant expiresAt) {
        public static ReceivedResponse from(BookInvitation i) {
            return new ReceivedResponse(i.getId(), i.getCode(), i.getBook().getId(), i.getBook().getName(),
                    i.getInviter().getNickname(), i.getExpiresAt());
        }
    }
}
