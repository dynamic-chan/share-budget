package com.sharedledger.domain.invitation.repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.sharedledger.domain.invitation.entity.BookInvitation;

import jakarta.persistence.LockModeType;

public interface BookInvitationRepository extends JpaRepository<BookInvitation, Long> {

    Optional<BookInvitation> findByCode(String code);

    boolean existsByCode(String code);

    /** 수락 시 사용 횟수 증가를 직렬화한다 (max_uses 초과 방지). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from BookInvitation i where i.code = :code")
    Optional<BookInvitation> findByCodeForUpdate(@Param("code") String code);

    /** 관리자 화면: 아직 쓸 수 있는 초대 */
    @Query("""
            select i from BookInvitation i left join fetch i.inviteeUser
            where i.book.id = :bookId and i.status = com.sharedledger.domain.invitation.entity.InvitationStatus.PENDING
              and i.expiresAt > :now
            order by i.createdAt desc
            """)
    List<BookInvitation> findPendingByBookId(@Param("bookId") Long bookId, @Param("now") Instant now);

    /** 내가 받은 초대 (USER 초대) */
    @Query("""
            select i from BookInvitation i join fetch i.book b join fetch i.inviter
            where i.inviteeUser.id = :userId
              and i.status = com.sharedledger.domain.invitation.entity.InvitationStatus.PENDING
              and i.expiresAt > :now and b.deletedAt is null
            order by i.createdAt desc
            """)
    List<BookInvitation> findReceivedPending(@Param("userId") Long userId, @Param("now") Instant now);

    @Query("""
            select count(i) > 0 from BookInvitation i
            where i.book.id = :bookId and i.inviteeUser.id = :userId
              and i.status = com.sharedledger.domain.invitation.entity.InvitationStatus.PENDING
              and i.expiresAt > :now
            """)
    boolean existsPendingForUser(@Param("bookId") Long bookId, @Param("userId") Long userId, @Param("now") Instant now);

    /** 가계부 삭제 시 남은 초대를 모두 회수 */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            update BookInvitation i set i.status = com.sharedledger.domain.invitation.entity.InvitationStatus.REVOKED
            where i.book.id = :bookId and i.status = com.sharedledger.domain.invitation.entity.InvitationStatus.PENDING
            """)
    int revokeAllPending(@Param("bookId") Long bookId);
}
