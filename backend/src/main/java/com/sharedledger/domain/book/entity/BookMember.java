package com.sharedledger.domain.book.entity;

import java.time.Instant;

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
 * 가계부 구성원. (book_id, user_id) 는 유일하며, 나가거나 제외돼도 행을 지우지 않고 상태만 바꾼다.
 * 다시 참여하면 같은 행을 {@link #rejoin} 으로 되살린다.
 */
@Getter
@Entity
@Table(name = "book_members")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class BookMember extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "book_id", nullable = false)
    private Book book;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private MemberRole role;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private MemberStatus status;

    @Column(name = "joined_at", nullable = false)
    private Instant joinedAt;

    @Column(name = "left_at")
    private Instant leftAt;

    @Column(name = "invitation_id")
    private Long invitationId;

    private BookMember(Book book, User user, MemberRole role, Long invitationId, Instant now) {
        this.book = book;
        this.user = user;
        this.role = role;
        this.status = MemberStatus.ACTIVE;
        this.joinedAt = now;
        this.invitationId = invitationId;
    }

    /** 가계부 생성자(개인 가계부 소유자 포함)는 ADMIN 으로 등록한다. */
    public static BookMember owner(Book book, User user, Instant now) {
        return new BookMember(book, user, MemberRole.ADMIN, null, now);
    }

    public static BookMember invited(Book book, User user, Long invitationId, Instant now) {
        return new BookMember(book, user, MemberRole.MEMBER, invitationId, now);
    }

    public boolean isActive() {
        return status == MemberStatus.ACTIVE;
    }

    public boolean isAdmin() {
        return isActive() && role == MemberRole.ADMIN;
    }

    public void changeRole(MemberRole role) {
        this.role = role;
    }

    public void leave(Instant now) {
        deactivate(MemberStatus.LEFT, now);
    }

    public void remove(Instant now) {
        deactivate(MemberStatus.REMOVED, now);
    }

    public void rejoin(Long invitationId, Instant now) {
        this.status = MemberStatus.ACTIVE;
        this.role = MemberRole.MEMBER;
        this.joinedAt = now;
        this.leftAt = null;
        this.invitationId = invitationId;
    }

    private void deactivate(MemberStatus status, Instant now) {
        this.status = status;
        this.leftAt = now;
    }
}
