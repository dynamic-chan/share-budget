package com.sharedledger.domain.auth.service;

import java.time.Clock;
import java.time.Instant;
import java.util.Map;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.sharedledger.domain.audit.service.AuditLogService;
import com.sharedledger.domain.book.entity.Book;
import com.sharedledger.domain.book.entity.BookMember;
import com.sharedledger.domain.book.repository.BookMemberRepository;
import com.sharedledger.domain.book.repository.BookRepository;
import com.sharedledger.domain.user.entity.LegalTerms;
import com.sharedledger.domain.user.entity.User;
import com.sharedledger.domain.user.entity.UserSetting;
import com.sharedledger.domain.user.repository.UserRepository;
import com.sharedledger.domain.user.repository.UserSettingRepository;
import com.sharedledger.global.error.BusinessException;
import com.sharedledger.global.error.ErrorCode;

import lombok.RequiredArgsConstructor;

/**
 * 새 계정 만들기 — 이메일 가입과 간편 로그인 가입이 함께 쓴다.
 * 사용자 + 약관 동의(D-32) + 개인 가계부(핵심 정책 1) + 개인 가계부 ADMIN 구성원 + 기본 설정을 호출자 트랜잭션 안에서 만든다.
 */
@Component
@RequiredArgsConstructor
public class AccountRegistrar {

    private final UserRepository userRepository;
    private final UserSettingRepository userSettingRepository;
    private final BookRepository bookRepository;
    private final BookMemberRepository bookMemberRepository;
    private final AuditLogService auditLogService;
    private final Clock clock;

    @Transactional(propagation = Propagation.MANDATORY)
    public User register(User user, Map<String, Object> auditDetail) {
        Instant now = clock.instant();
        user.agreeToTerms(LegalTerms.CURRENT_VERSION, now);
        try {
            userRepository.saveAndFlush(user);
        } catch (DataIntegrityViolationException e) {
            // 동시에 같은 이메일로 가입한 경우 (uk_users_email)
            throw new BusinessException(ErrorCode.DUPLICATE_EMAIL);
        }

        Book personalBook = bookRepository.save(Book.personal(user));
        bookMemberRepository.save(BookMember.owner(personalBook, user, now));
        UserSetting setting = UserSetting.defaults(user.getId());
        setting.changeDefaultBook(personalBook.getId());
        userSettingRepository.save(setting);

        auditLogService.record(user.getId(), personalBook.getId(), "USER_SIGNED_UP", "USER", user.getId(), auditDetail);
        return user;
    }
}
