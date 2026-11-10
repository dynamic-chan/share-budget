package com.sharedledger.domain.book.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.sharedledger.domain.book.entity.Book;
import com.sharedledger.domain.book.entity.BookMember;
import com.sharedledger.domain.book.repository.BookMemberRepository;
import com.sharedledger.domain.book.repository.BookRepository;
import com.sharedledger.global.error.BusinessException;
import com.sharedledger.global.error.ErrorCode;

import lombok.RequiredArgsConstructor;

/**
 * 가계부 접근 권한 검증의 단일 진입점 (CLAUDE.md 규칙). 가계부 하위 모든 API 는 여기를 먼저 거친다.
 * <ul>
 *   <li>삭제된 가계부·비구성원·나간/제외된 구성원 → 404 BOOK_NOT_FOUND (존재 여부 비노출)</li>
 *   <li>구성원이지만 ADMIN 이 아님 → 403 FORBIDDEN</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
public class BookAccessService {

    private final BookRepository bookRepository;
    private final BookMemberRepository bookMemberRepository;

    @Transactional(readOnly = true)
    public BookMember requireMember(Long bookId, Long userId) {
        BookMember member = bookMemberRepository.findByBookIdAndUserId(bookId, userId)
                .filter(BookMember::isActive)
                .orElseThrow(() -> new BusinessException(ErrorCode.BOOK_NOT_FOUND));
        if (member.getBook().isDeleted()) {
            throw new BusinessException(ErrorCode.BOOK_NOT_FOUND);
        }
        return member;
    }

    @Transactional(readOnly = true)
    public BookMember requireAdmin(Long bookId, Long userId) {
        BookMember member = requireMember(bookId, userId);
        if (!member.isAdmin()) {
            throw new BusinessException(ErrorCode.FORBIDDEN);
        }
        return member;
    }

    /**
     * 구성원·권한을 바꾸는 작업용: 가계부 행을 잠근 뒤 ADMIN 을 검증한다 (같은 트랜잭션 안에서 호출).
     */
    @Transactional
    public BookMember lockAndRequireAdmin(Long bookId, Long userId) {
        lockBook(bookId);
        return requireAdmin(bookId, userId);
    }

    @Transactional
    public BookMember lockAndRequireMember(Long bookId, Long userId) {
        lockBook(bookId);
        return requireMember(bookId, userId);
    }

    public static void requireShared(Book book) {
        if (book.isPersonal()) {
            throw new BusinessException(ErrorCode.PERSONAL_BOOK_RESTRICTED);
        }
    }

    private void lockBook(Long bookId) {
        bookRepository.findActiveByIdForUpdate(bookId)
                .orElseThrow(() -> new BusinessException(ErrorCode.BOOK_NOT_FOUND));
    }
}
