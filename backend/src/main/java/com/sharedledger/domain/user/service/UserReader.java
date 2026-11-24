package com.sharedledger.domain.user.service;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.sharedledger.domain.auth.service.EmailVerificationPolicy;
import com.sharedledger.domain.book.entity.Book;
import com.sharedledger.domain.book.entity.BookType;
import com.sharedledger.domain.book.repository.BookRepository;
import com.sharedledger.domain.transaction.repository.TransactionRepository;
import com.sharedledger.domain.user.dto.UserResponse;
import com.sharedledger.domain.user.entity.User;
import com.sharedledger.domain.user.repository.UserRepository;
import com.sharedledger.global.error.BusinessException;
import com.sharedledger.global.error.ErrorCode;

import lombok.RequiredArgsConstructor;

/** 여러 서비스가 공유하는 사용자 조회 로직 */
@Component
@RequiredArgsConstructor
public class UserReader {

    private final UserRepository userRepository;
    private final BookRepository bookRepository;
    private final TransactionRepository transactionRepository;
    private final EmailVerificationPolicy emailVerificationPolicy;

    /**
     * 토큰은 유효하지만 탈퇴한 사용자면 401 로 응답해 프론트가 로그아웃하도록 한다.
     */
    @Transactional(readOnly = true)
    public User getActiveUser(Long userId) {
        return userRepository.findById(userId)
                .filter(User::isActive)
                .orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHORIZED));
    }

    @Transactional(readOnly = true)
    public Long personalBookId(Long userId) {
        return bookRepository.findByOwnerIdAndTypeAndDeletedAtIsNull(userId, BookType.PERSONAL)
                .map(Book::getId)
                .orElse(null);
    }

    /** 마지막으로 거래를 기록한 가계부 (D-43). 기록이 없으면 null */
    @Transactional(readOnly = true)
    public Long lastUsedBookId(Long userId) {
        return transactionRepository.findRecentBookIds(userId, PageRequest.of(0, 1)).stream().findFirst().orElse(null);
    }

    @Transactional(readOnly = true)
    public UserResponse toResponse(User user) {
        return UserResponse.of(user, personalBookId(user.getId()), lastUsedBookId(user.getId()),
                emailVerificationPolicy.isSatisfiedBy(user));
    }
}
