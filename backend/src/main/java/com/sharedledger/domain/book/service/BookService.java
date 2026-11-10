package com.sharedledger.domain.book.service;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.sharedledger.domain.audit.service.AuditLogService;
import com.sharedledger.domain.book.dto.BookRequests;
import com.sharedledger.domain.book.dto.BookResponse;
import com.sharedledger.domain.book.entity.Book;
import com.sharedledger.domain.book.entity.BookMember;
import com.sharedledger.domain.book.entity.MemberStatus;
import com.sharedledger.domain.book.repository.BookMemberRepository;
import com.sharedledger.domain.book.repository.BookRepository;
import com.sharedledger.domain.invitation.repository.BookInvitationRepository;
import com.sharedledger.domain.user.entity.User;
import com.sharedledger.domain.user.service.UserReader;

import lombok.RequiredArgsConstructor;

/** 가계부 생성·조회·수정·삭제 (F02) */
@Service
@RequiredArgsConstructor
public class BookService {

    private final BookRepository bookRepository;
    private final BookMemberRepository bookMemberRepository;
    private final BookInvitationRepository invitationRepository;
    private final BookAccessService bookAccessService;
    private final UserReader userReader;
    private final AuditLogService auditLogService;
    private final Clock clock;

    /** 내 가계부 목록: 개인 가계부 + 참여 중인 공유 가계부 */
    @Transactional(readOnly = true)
    public List<BookResponse> list(Long userId) {
        List<BookMember> memberships = bookMemberRepository.findActiveWithBookByUserId(userId);
        if (memberships.isEmpty()) {
            return List.of();
        }
        Map<Long, Long> counts = bookMemberRepository
                .countActiveByBookIds(memberships.stream().map(m -> m.getBook().getId()).toList())
                .stream()
                .collect(Collectors.toMap(BookMemberRepository.ActiveMemberCount::getBookId,
                        BookMemberRepository.ActiveMemberCount::getCount));
        return memberships.stream()
                .map(m -> BookResponse.of(m.getBook(), m.getRole(), counts.getOrDefault(m.getBook().getId(), 0L)))
                .toList();
    }

    /** 공유 가계부 생성. 생성자는 최초 ADMIN (원본 4-1). 개수 제한 없음. */
    @Transactional
    public BookResponse create(Long userId, BookRequests.Create request) {
        User creator = userReader.getActiveUser(userId);
        Book book = bookRepository.save(Book.shared(creator, request.name().trim(), trimToNull(request.description()),
                upper(request.color())));
        BookMember admin = bookMemberRepository.save(BookMember.owner(book, creator, clock.instant()));
        auditLogService.record(userId, book.getId(), "BOOK_CREATED", "BOOK", book.getId(), Map.of("name", book.getName()));
        return BookResponse.of(book, admin.getRole(), 1);
    }

    @Transactional(readOnly = true)
    public BookResponse get(Long bookId, Long userId) {
        BookMember member = bookAccessService.requireMember(bookId, userId);
        return toResponse(member);
    }

    /** 이름·설명·색상 변경 (ADMIN). 개인 가계부는 본인이 ADMIN 이므로 이름을 바꿀 수 있다. */
    @Transactional
    public BookResponse update(Long bookId, Long userId, BookRequests.Update request) {
        BookMember admin = bookAccessService.requireAdmin(bookId, userId);
        Book book = admin.getBook();
        book.update(request.name().trim(), trimToNull(request.description()), upper(request.color()));
        auditLogService.record(userId, bookId, "BOOK_UPDATED", "BOOK", bookId, Map.of("name", book.getName()));
        return toResponse(admin);
    }

    /**
     * 공유 가계부 삭제 (ADMIN, 소프트 삭제). 거래·정산 데이터는 보존되며 구성원은 더 이상 접근할 수 없다.
     * 남아 있는 초대는 모두 회수한다. 개인 가계부는 삭제할 수 없다.
     */
    @Transactional
    public void delete(Long bookId, Long userId) {
        BookMember admin = bookAccessService.lockAndRequireAdmin(bookId, userId);
        Book book = admin.getBook();
        BookAccessService.requireShared(book);
        book.markDeleted(clock.instant());
        auditLogService.record(userId, bookId, "BOOK_DELETED", "BOOK", bookId, Map.of("name", book.getName()));
        invitationRepository.revokeAllPending(bookId);
    }

    private BookResponse toResponse(BookMember member) {
        Book book = member.getBook();
        return BookResponse.of(book, member.getRole(), bookMemberRepository.countByBookIdAndStatus(book.getId(), MemberStatus.ACTIVE));
    }

    private static String trimToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static String upper(String color) {
        return color == null || color.isBlank() ? null : color.toUpperCase();
    }
}
