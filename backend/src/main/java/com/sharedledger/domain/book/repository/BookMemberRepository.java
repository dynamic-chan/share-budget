package com.sharedledger.domain.book.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.sharedledger.domain.book.entity.BookMember;
import com.sharedledger.domain.book.entity.MemberRole;
import com.sharedledger.domain.book.entity.MemberStatus;

public interface BookMemberRepository extends JpaRepository<BookMember, Long> {

    Optional<BookMember> findByBookIdAndUserId(Long bookId, Long userId);

    List<BookMember> findByUserIdAndStatus(Long userId, MemberStatus status);

    List<BookMember> findByBookIdAndStatus(Long bookId, MemberStatus status);

    /** 사용자의 활성 멤버십을 가계부와 함께 조회 (삭제된 가계부 제외). 개인 가계부가 먼저 온다. */
    @Query("""
            select m from BookMember m join fetch m.book b
            where m.user.id = :userId and m.status = com.sharedledger.domain.book.entity.MemberStatus.ACTIVE
              and b.deletedAt is null
            order by case when b.type = com.sharedledger.domain.book.entity.BookType.PERSONAL then 0 else 1 end,
                     m.joinedAt, b.id
            """)
    List<BookMember> findActiveWithBookByUserId(@Param("userId") Long userId);

    /** 가계부의 활성 구성원 + 사용자 정보. 관리자가 먼저 온다. */
    @Query("""
            select m from BookMember m join fetch m.user
            where m.book.id = :bookId and m.status = com.sharedledger.domain.book.entity.MemberStatus.ACTIVE
            order by case when m.role = com.sharedledger.domain.book.entity.MemberRole.ADMIN then 0 else 1 end,
                     m.joinedAt, m.id
            """)
    List<BookMember> findActiveWithUserByBookId(@Param("bookId") Long bookId);

    interface ActiveMemberCount {
        Long getBookId();

        long getCount();
    }

    @Query("""
            select m.book.id as bookId, count(m) as count from BookMember m
            where m.book.id in :bookIds and m.status = com.sharedledger.domain.book.entity.MemberStatus.ACTIVE
            group by m.book.id
            """)
    List<ActiveMemberCount> countActiveByBookIds(@Param("bookIds") Collection<Long> bookIds);

    long countByBookIdAndStatus(Long bookId, MemberStatus status);

    long countByBookIdAndStatusAndRole(Long bookId, MemberStatus status, MemberRole role);
}
