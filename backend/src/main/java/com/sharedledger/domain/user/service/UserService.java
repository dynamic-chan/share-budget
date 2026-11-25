package com.sharedledger.domain.user.service;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.sharedledger.domain.audit.service.AuditLogService;
import com.sharedledger.domain.auth.oauth.service.SocialAccountService;
import com.sharedledger.domain.auth.entity.RevokeReason;
import com.sharedledger.domain.auth.service.ClientInfo;
import com.sharedledger.domain.auth.service.RefreshTokenService;
import com.sharedledger.domain.auth.service.SessionIssuer;
import com.sharedledger.domain.auth.service.SessionIssuer.AuthSession;
import com.sharedledger.domain.book.entity.Book;
import com.sharedledger.domain.book.entity.BookMember;
import com.sharedledger.domain.book.entity.MemberRole;
import com.sharedledger.domain.book.entity.MemberStatus;
import com.sharedledger.domain.book.repository.BookMemberRepository;
import com.sharedledger.domain.book.repository.BookRepository;
import com.sharedledger.domain.transaction.imports.repository.MerchantCategoryRuleRepository;
import com.sharedledger.domain.user.dto.UserRequests;
import com.sharedledger.domain.user.dto.UserResponse;
import com.sharedledger.domain.user.dto.UserSettingsResponse;
import com.sharedledger.domain.user.entity.User;
import com.sharedledger.domain.user.entity.UserSetting;
import com.sharedledger.domain.user.repository.UserRepository;
import com.sharedledger.domain.user.repository.UserSettingRepository;
import com.sharedledger.global.error.BusinessException;
import com.sharedledger.global.error.ErrorCode;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/** 내 정보·비밀번호·설정·회원 탈퇴 */
@Service
@RequiredArgsConstructor
@Slf4j
public class UserService {

    private final UserReader userReader;
    private final UserRepository userRepository;
    private final UserSettingRepository userSettingRepository;
    private final BookMemberRepository bookMemberRepository;
    private final BookRepository bookRepository;
    private final PasswordEncoder passwordEncoder;
    private final RefreshTokenService refreshTokenService;
    private final SessionIssuer sessionIssuer;
    private final AuditLogService auditLogService;
    private final SocialAccountService socialAccountService;
    private final MerchantCategoryRuleRepository merchantCategoryRuleRepository;
    private final Clock clock;

    @Transactional(readOnly = true)
    public UserResponse getMe(Long userId) {
        return userReader.toResponse(userReader.getActiveUser(userId));
    }

    @Transactional
    public UserResponse updateProfile(Long userId, UserRequests.UpdateProfile request) {
        User user = userReader.getActiveUser(userId);
        user.changeNickname(request.nickname().trim());
        return userReader.toResponse(user);
    }

    /**
     * 비밀번호 변경 후 모든 기기의 Refresh Token 을 폐기하고, 현재 기기에는 새 세션을 발급한다.
     */
    @Transactional
    public AuthSession changePassword(Long userId, UserRequests.ChangePassword request, ClientInfo client) {
        User user = userReader.getActiveUser(userId);
        if (!user.hasPassword()) {
            throw new BusinessException(ErrorCode.PASSWORD_NOT_SET);
        }
        if (!passwordEncoder.matches(request.currentPassword(), user.getPasswordHash())) {
            throw new BusinessException(ErrorCode.PASSWORD_MISMATCH);
        }
        if (passwordEncoder.matches(request.newPassword(), user.getPasswordHash())) {
            throw new BusinessException(ErrorCode.SAME_AS_CURRENT_PASSWORD);
        }
        user.changePasswordHash(passwordEncoder.encode(request.newPassword()));
        auditLogService.record(userId, null, "PASSWORD_CHANGED", "USER", userId, Map.of());
        // 벌크 UPDATE 전에 변경 내용이 flush 된다 (flushAutomatically)
        refreshTokenService.revokeAllForUser(userId, RevokeReason.PASSWORD_CHANGED);
        return sessionIssuer.start(user, client);
    }

    /**
     * 소셜로만 가입한 계정의 비밀번호 만들기. 이메일이 있으면 이메일 + 비밀번호로도 로그인할 수 있게 된다.
     * 다른 기기의 세션은 그대로 두고 현재 기기에 새 세션을 발급한다(비밀번호 변경과 같은 응답 형식).
     */
    @Transactional
    public AuthSession createPassword(Long userId, UserRequests.CreatePassword request, ClientInfo client) {
        User user = userReader.getActiveUser(userId);
        if (user.hasPassword()) {
            throw new BusinessException(ErrorCode.PASSWORD_ALREADY_SET);
        }
        if (user.getEmail() == null) {
            throw new BusinessException(ErrorCode.PASSWORD_REQUIRES_EMAIL);
        }
        user.changePasswordHash(passwordEncoder.encode(request.newPassword()));
        auditLogService.record(userId, null, "PASSWORD_CREATED", "USER", userId, Map.of());
        return sessionIssuer.start(user, client);
    }

    /**
     * 회원 탈퇴 (D-13).
     * <ul>
     *   <li>다른 활성 구성원이 있는 공유 가계부의 유일한 ADMIN 이면 탈퇴 불가 → 위임 필요</li>
     *   <li>개인 가계부와 혼자 남은 공유 가계부는 소프트 삭제</li>
     *   <li>그 외 공유 가계부에서는 나가기(LEFT). 과거 거래·정산 기록은 유지</li>
     *   <li>사용자 정보 익명화 + 모든 Refresh Token 폐기 + 소셜 연결 삭제·제공자 연결 끊기(D-37) + 가맹점 카테고리 규칙 삭제</li>
     *   <li>비밀번호가 있으면 재확인, 소셜 전용 계정은 로그인 상태로 확인한다</li>
     * </ul>
     */
    @Transactional
    public void withdraw(Long userId, UserRequests.Withdraw request) {
        User user = userReader.getActiveUser(userId);
        if (user.hasPassword() && (request.password() == null
                || !passwordEncoder.matches(request.password(), user.getPasswordHash()))) {
            throw new BusinessException(ErrorCode.PASSWORD_MISMATCH);
        }

        List<BookMember> memberships = lockMemberships(userId);
        List<String> needsTransfer = booksNeedingAdminTransfer(memberships);
        if (!needsTransfer.isEmpty()) {
            throw new BusinessException(ErrorCode.ADMIN_TRANSFER_REQUIRED,
                    "다음 공유 가계부의 관리자 권한을 다른 구성원에게 넘긴 뒤 탈퇴해 주세요: " + String.join(", ", needsTransfer));
        }
        removeAccount(user, memberships, "USER_WITHDRAWN");
    }

    /**
     * 인증 기한이 지난 미인증 계정 삭제 (D-53). 정리 작업이 계정마다 따로 부른다.
     * 탈퇴와 같은 방식(익명화·이메일 비우기)이라 진짜 주인이 같은 이메일로 다시 가입할 수 있다.
     * 그 사이 인증했거나 기한이 바뀌었으면 지우지 않는다.
     * 인증 전에는 초대 수락·공유 가계부 만들기를 할 수 없어 보통 개인 가계부뿐이지만,
     * 다른 구성원이 있는 공유 가계부의 유일한 관리자라면 관리자가 사라지지 않도록 지우지 않는다.
     *
     * @return 지웠으면 true
     */
    @Transactional
    public boolean deleteExpiredUnverified(Long userId) {
        Instant now = clock.instant();
        Optional<User> found = userRepository.findById(userId)
                .filter(User::isActive)
                .filter(u -> u.pendingVerificationDeadline() != null && !u.pendingVerificationDeadline().isAfter(now));
        if (found.isEmpty()) {
            return false;
        }
        List<BookMember> memberships = lockMemberships(userId);
        if (!booksNeedingAdminTransfer(memberships).isEmpty()) {
            log.warn("인증 기한이 지났지만 공유 가계부의 유일한 관리자라 지우지 않음: userId={}", userId);
            return false;
        }
        removeAccount(found.get(), memberships, "USER_DELETED_UNVERIFIED");
        return true;
    }

    /**
     * 나가기·강등·다른 관리자의 탈퇴와 동시에 일어나 관리자가 0명이 되지 않도록 공유 가계부 행을 잠근 뒤 다시 읽는다.
     * 여러 가계부를 잠그므로 교착을 피하려고 id 순서로 잠근다
     */
    private List<BookMember> lockMemberships(Long userId) {
        bookMemberRepository.findActiveWithBookByUserId(userId).stream()
                .map(BookMember::getBook)
                .filter(book -> !book.isPersonal())
                .map(Book::getId)
                .sorted()
                .forEach(bookRepository::findActiveByIdForUpdate);
        return bookMemberRepository.findActiveWithBookByUserId(userId);
    }

    private List<String> booksNeedingAdminTransfer(List<BookMember> memberships) {
        List<String> needsTransfer = new ArrayList<>();
        for (BookMember membership : memberships) {
            if (isLastAdminWithOthers(membership)) {
                needsTransfer.add(membership.getBook().getName());
            }
        }
        return needsTransfer;
    }

    /** 탈퇴 처리 본체 (D-13): 가계부 정리 → 익명화 → 소셜 연결·가맹점 규칙 삭제 → 감사 로그 → 세션 폐기 */
    private void removeAccount(User user, List<BookMember> memberships, String auditAction) {
        Long userId = user.getId();
        Instant now = clock.instant();
        for (BookMember membership : memberships) {
            Book book = membership.getBook();
            if (book.isPersonal() || activeMemberCount(book) == 1) {
                book.markDeleted(now);
            }
            membership.leave(now);
        }
        user.withdraw(now);
        socialAccountService.removeAllForWithdrawal(userId);
        merchantCategoryRuleRepository.deleteAllByUserId(userId);   // 가맹점 이름(소비 기록)은 남기지 않는다
        auditLogService.record(userId, null, auditAction, "USER", userId,
                Map.of("leftBooks", memberships.size()));
        refreshTokenService.revokeAllForUser(userId, RevokeReason.WITHDRAWN);
    }

    /** 설정 행이 없던 사용자(예: 수동 생성)는 기본값으로 만들어 반환하므로 쓰기 트랜잭션이다. */
    @Transactional
    public UserSettingsResponse getSettings(Long userId) {
        return UserSettingsResponse.from(getOrCreateSettings(userId));
    }

    @Transactional
    public UserSettingsResponse updateSettings(Long userId, UserRequests.UpdateSettings request) {
        UserSetting setting = getOrCreateSettings(userId);
        setting.update(request.weekStartDay(), request.theme(), request.notifyNewTransaction(),
                request.notifyBudgetExceeded(), request.notifySettlement());
        return UserSettingsResponse.from(setting);
    }

    private UserSetting getOrCreateSettings(Long userId) {
        userReader.getActiveUser(userId);
        return userSettingRepository.findById(userId)
                .orElseGet(() -> userSettingRepository.save(UserSetting.defaults(userId)));
    }

    private boolean isLastAdminWithOthers(BookMember membership) {
        Book book = membership.getBook();
        if (book.isPersonal() || !membership.isAdmin()) {
            return false;
        }
        long admins = bookMemberRepository.countByBookIdAndStatusAndRole(book.getId(), MemberStatus.ACTIVE, MemberRole.ADMIN);
        return admins == 1 && activeMemberCount(book) > 1;
    }

    private long activeMemberCount(Book book) {
        return bookMemberRepository.countByBookIdAndStatus(book.getId(), MemberStatus.ACTIVE);
    }
}
