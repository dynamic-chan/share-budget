package com.sharedledger.domain.book.service;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.sharedledger.domain.audit.service.AuditLogService;
import com.sharedledger.domain.book.dto.MemberResponse;
import com.sharedledger.domain.book.entity.Book;
import com.sharedledger.domain.book.entity.BookMember;
import com.sharedledger.domain.book.entity.MemberRole;
import com.sharedledger.domain.book.entity.MemberStatus;
import com.sharedledger.domain.book.repository.BookMemberRepository;
import com.sharedledger.global.error.BusinessException;
import com.sharedledger.global.error.ErrorCode;

import lombok.RequiredArgsConstructor;

/**
 * 구성원 목록·권한 변경·제외·나가기.
 * 변경 작업은 가계부 행을 잠근 뒤 수행해 "마지막 관리자" 규칙(D-10)이 동시 요청에도 지켜지게 한다.
 */
@Service
@RequiredArgsConstructor
public class MemberService {

    private final BookAccessService bookAccessService;
    private final BookMemberRepository bookMemberRepository;
    private final AuditLogService auditLogService;
    private final Clock clock;

    @Transactional(readOnly = true)
    public List<MemberResponse> list(Long bookId, Long userId) {
        bookAccessService.requireMember(bookId, userId);
        return bookMemberRepository.findActiveWithUserByBookId(bookId).stream()
                .map(m -> MemberResponse.of(m, userId))
                .toList();
    }

    /** 권한 변경 (ADMIN). 마지막 ADMIN 은 MEMBER 로 내릴 수 없다. */
    @Transactional
    public MemberResponse changeRole(Long bookId, Long memberId, MemberRole role, Long userId) {
        BookMember admin = bookAccessService.lockAndRequireAdmin(bookId, userId);
        BookAccessService.requireShared(admin.getBook());
        BookMember target = activeMemberOf(bookId, memberId);

        if (target.getRole() != role) {
            if (target.getRole() == MemberRole.ADMIN && adminCount(bookId) == 1) {
                throw new BusinessException(ErrorCode.LAST_ADMIN);
            }
            target.changeRole(role);
            auditLogService.record(userId, bookId, "MEMBER_ROLE_CHANGED", "BOOK_MEMBER", target.getId(),
                    Map.of("userId", target.getUser().getId(), "role", role.name()));
        }
        return MemberResponse.of(target, userId);
    }

    /** 구성원 제외 (ADMIN). 자기 자신은 제외할 수 없고 나가기를 써야 한다. 과거 거래 기록은 유지된다 (D-09). */
    @Transactional
    public void remove(Long bookId, Long memberId, Long userId) {
        BookMember admin = bookAccessService.lockAndRequireAdmin(bookId, userId);
        BookAccessService.requireShared(admin.getBook());
        BookMember target = activeMemberOf(bookId, memberId);
        if (target.getId().equals(admin.getId())) {
            throw new BusinessException(ErrorCode.CANNOT_TARGET_SELF);
        }
        target.remove(clock.instant());
        auditLogService.record(userId, bookId, "MEMBER_REMOVED", "BOOK_MEMBER", target.getId(),
                Map.of("userId", target.getUser().getId()));
    }

    /**
     * 가계부 나가기. 다른 구성원이 있는데 내가 마지막 ADMIN 이면 위임이 필요하다.
     * 내가 마지막 구성원이면 가계부도 함께 삭제된다 (회원 탈퇴 규칙과 동일).
     */
    @Transactional
    public void leave(Long bookId, Long userId) {
        BookMember me = bookAccessService.lockAndRequireMember(bookId, userId);
        Book book = me.getBook();
        BookAccessService.requireShared(book);

        long activeMembers = bookMemberRepository.countByBookIdAndStatus(bookId, MemberStatus.ACTIVE);
        if (me.isAdmin() && adminCount(bookId) == 1 && activeMembers > 1) {
            throw new BusinessException(ErrorCode.LAST_ADMIN);
        }
        Instant now = clock.instant();
        if (activeMembers == 1) {
            book.markDeleted(now);
        }
        me.leave(now);
        auditLogService.record(userId, bookId, "MEMBER_LEFT", "BOOK_MEMBER", me.getId(),
                Map.of("bookDeleted", activeMembers == 1));
    }

    private BookMember activeMemberOf(Long bookId, Long memberId) {
        return bookMemberRepository.findById(memberId)
                .filter(m -> m.getBook().getId().equals(bookId) && m.isActive())
                .orElseThrow(() -> new BusinessException(ErrorCode.MEMBER_NOT_FOUND));
    }

    private long adminCount(Long bookId) {
        return bookMemberRepository.countByBookIdAndStatusAndRole(bookId, MemberStatus.ACTIVE, MemberRole.ADMIN);
    }
}
