package com.sharedledger.domain.invitation.entity;

import java.time.Instant;

import com.sharedledger.domain.book.entity.Book;
import com.sharedledger.domain.user.entity.User;
import com.sharedledger.global.entity.BaseTimeEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 가계부 초대 (D-12).
 * <ul>
 *   <li>CODE: 코드/링크를 아는 사람이 수락. 만료일·최대 사용 횟수. 수락해도 PENDING 유지(재사용)</li>
 *   <li>USER: 가입한 특정 사용자에게 보냄. 수락 또는 거절로 종료</li>
 * </ul>
 */
@Getter
@Entity
@Table(name = "book_invitations")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class BookInvitation extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "book_id", nullable = false)
    private Book book;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "inviter_id", nullable = false)
    private User inviter;

    @Enumerated(EnumType.STRING)
    @Column(name = "invite_type", nullable = false, length = 20)
    private InviteType inviteType;

    @Column(nullable = false, length = 16)
    private String code;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "invitee_user_id")
    private User inviteeUser;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private InvitationStatus status;

    @Column(name = "max_uses")
    private Integer maxUses;

    @Column(name = "used_count", nullable = false)
    private int usedCount;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "responded_at")
    private Instant respondedAt;

    private BookInvitation(Book book, User inviter, InviteType type, String code, User invitee,
                           Integer maxUses, Instant expiresAt) {
        this.book = book;
        this.inviter = inviter;
        this.inviteType = type;
        this.code = code;
        this.inviteeUser = invitee;
        this.status = InvitationStatus.PENDING;
        this.maxUses = maxUses;
        this.usedCount = 0;
        this.expiresAt = expiresAt;
    }

    public static BookInvitation forCode(Book book, User inviter, String code, Integer maxUses, Instant expiresAt) {
        return new BookInvitation(book, inviter, InviteType.CODE, code, null, maxUses, expiresAt);
    }

    public static BookInvitation forUser(Book book, User inviter, User invitee, String code, Instant expiresAt) {
        return new BookInvitation(book, inviter, InviteType.USER, code, invitee, null, expiresAt);
    }

    public boolean isExpired(Instant now) {
        return !now.isBefore(expiresAt);
    }

    public boolean isUsable(Instant now) {
        return status == InvitationStatus.PENDING
                && !isExpired(now)
                && (maxUses == null || usedCount < maxUses);
    }

    /** 수락 처리. CODE 는 사용 횟수만 늘리고 계속 쓸 수 있으며, USER 는 ACCEPTED 로 종료한다. */
    public void accept(Instant now) {
        this.usedCount++;
        this.respondedAt = now;
        if (inviteType == InviteType.USER) {
            this.status = InvitationStatus.ACCEPTED;
        }
    }

    public void decline(Instant now) {
        this.status = InvitationStatus.DECLINED;
        this.respondedAt = now;
    }

    public void revoke() {
        this.status = InvitationStatus.REVOKED;
    }

    public void expire() {
        this.status = InvitationStatus.EXPIRED;
    }
}
