package com.sharedledger.domain.invitation.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.sharedledger.domain.audit.service.AuditLogService;
import com.sharedledger.domain.auth.service.EmailVerificationPolicy;
import com.sharedledger.domain.book.dto.BookResponse;
import com.sharedledger.domain.book.entity.Book;
import com.sharedledger.domain.book.entity.BookMember;
import com.sharedledger.domain.book.entity.MemberStatus;
import com.sharedledger.domain.book.repository.BookMemberRepository;
import com.sharedledger.domain.book.service.BookAccessService;
import com.sharedledger.domain.invitation.dto.InvitationDtos.CreateRequest;
import com.sharedledger.domain.invitation.dto.InvitationDtos.InvitationResponse;
import com.sharedledger.domain.invitation.dto.InvitationDtos.PreviewResponse;
import com.sharedledger.domain.invitation.dto.InvitationDtos.ReceivedResponse;
import com.sharedledger.domain.invitation.entity.BookInvitation;
import com.sharedledger.domain.invitation.entity.InvitationStatus;
import com.sharedledger.domain.invitation.entity.InviteType;
import com.sharedledger.domain.invitation.repository.BookInvitationRepository;
import com.sharedledger.domain.user.entity.User;
import com.sharedledger.domain.user.repository.UserRepository;
import com.sharedledger.domain.user.service.UserReader;
import com.sharedledger.global.error.BusinessException;
import com.sharedledger.global.error.ErrorCode;
import com.sharedledger.global.error.TooManyRequestsException;
import com.sharedledger.global.security.ratelimit.FixedWindowCounter;

import lombok.RequiredArgsConstructor;

/**
 * 가계부 초대 (D-12).
 * <ul>
 *   <li>CODE: 코드·링크를 아는 로그인 사용자 누구나 수락. 만료일·최대 사용 횟수</li>
 *   <li>USER: 가입한 특정 사용자에게만 보이고 그 사람만 수락·거절</li>
 *   <li>개인 가계부는 초대 불가 (원본 6-8)</li>
 * </ul>
 * 볼 권한이 없는 초대는 존재 여부를 숨기기 위해 404, 만료·회수·소진된 초대는 410.
 */
@Service
@RequiredArgsConstructor
public class InvitationService {

    private static final int DEFAULT_EXPIRES_DAYS = 7;
    private static final int MAX_CODE_ATTEMPTS = 5;
    /**
     * 이메일 지정 초대는 한 사람당 시간당 횟수를 제한한다. 없는 이메일이면 "가입하지 않은 사용자"라고 알려 주므로,
     * 제한이 없으면 이메일 목록을 넣어 가입 여부를 대량으로 알아낼 수 있다 (실패한 시도도 센다)
     */
    static final int USER_INVITES_PER_HOUR = 20;

    private final BookInvitationRepository invitationRepository;
    private final BookMemberRepository bookMemberRepository;
    private final BookAccessService bookAccessService;
    private final UserRepository userRepository;
    private final UserReader userReader;
    private final InvitationCodeGenerator codeGenerator;
    private final AuditLogService auditLogService;
    private final FixedWindowCounter rateCounter;
    private final EmailVerificationPolicy emailVerificationPolicy;
    private final Clock clock;

    @Transactional
    public InvitationResponse create(Long bookId, Long userId, CreateRequest request) {
        BookMember admin = bookAccessService.requireAdmin(bookId, userId);
        Book book = admin.getBook();
        BookAccessService.requireShared(book);

        Instant now = clock.instant();
        int days = request.expiresInDays() == null ? DEFAULT_EXPIRES_DAYS : request.expiresInDays();
        Instant expiresAt = now.plus(Duration.ofDays(days));
        if (request.type() == InviteType.USER) {
            rateCounter.hit("invite:user:" + userId, USER_INVITES_PER_HOUR, Duration.ofHours(1), Duration.ofHours(1))
                    .ifPresent(wait -> {
                        throw new TooManyRequestsException(ErrorCode.TOO_MANY_REQUESTS, wait);
                    });
        }
        String code = newUniqueCode();

        BookInvitation invitation = switch (request.type()) {
            case CODE -> BookInvitation.forCode(book, admin.getUser(), code, request.maxUses(), expiresAt);
            case USER -> BookInvitation.forUser(book, admin.getUser(), findInvitee(book, request.email(), now), code, expiresAt);
        };
        invitationRepository.save(invitation);
        auditLogService.record(userId, bookId, "INVITATION_CREATED", "BOOK_INVITATION", invitation.getId(),
                Map.of("type", request.type().name()));
        return InvitationResponse.from(invitation);
    }

    @Transactional(readOnly = true)
    public List<InvitationResponse> listPending(Long bookId, Long userId) {
        bookAccessService.requireAdmin(bookId, userId);
        return invitationRepository.findPendingByBookId(bookId, clock.instant()).stream()
                .map(InvitationResponse::from)
                .toList();
    }

    @Transactional
    public void revoke(Long bookId, Long invitationId, Long userId) {
        bookAccessService.requireAdmin(bookId, userId);
        BookInvitation invitation = invitationRepository.findById(invitationId)
                .filter(i -> i.getBook().getId().equals(bookId))
                .orElseThrow(() -> new BusinessException(ErrorCode.INVITATION_NOT_FOUND));
        if (invitation.getStatus() == InvitationStatus.PENDING) {
            invitation.revoke();
            auditLogService.record(userId, bookId, "INVITATION_REVOKED", "BOOK_INVITATION", invitationId, Map.of());
        }
    }

    @Transactional(readOnly = true)
    public PreviewResponse preview(String rawCode, Long userId) {
        BookInvitation invitation = findVisible(invitationRepository.findByCode(InvitationCodeGenerator.normalize(rawCode)), userId);
        requireUsable(invitation, clock.instant());
        Book book = invitation.getBook();
        boolean alreadyMember = bookMemberRepository.findByBookIdAndUserId(book.getId(), userId)
                .filter(BookMember::isActive).isPresent();
        long memberCount = bookMemberRepository.countByBookIdAndStatus(book.getId(), MemberStatus.ACTIVE);
        return PreviewResponse.of(invitation, memberCount, alreadyMember);
    }

    /**
     * 초대 수락 → 구성원 등록. 예전에 나갔거나 제외된 사용자는 같은 행을 되살린다 (uk_book_members_book_user).
     * 초대 행을 잠가 동시 수락으로 max_uses 를 넘지 않게 한다.
     */
    @Transactional
    public BookResponse accept(String rawCode, Long userId) {
        User user = userReader.getActiveUser(userId);
        BookInvitation invitation = findVisible(
                invitationRepository.findByCodeForUpdate(InvitationCodeGenerator.normalize(rawCode)), userId);
        Instant now = clock.instant();
        requireUsable(invitation, now);
        Book book = invitation.getBook();

        Optional<BookMember> existing = bookMemberRepository.findByBookIdAndUserId(book.getId(), userId);
        if (existing.filter(BookMember::isActive).isPresent()) {
            throw new BusinessException(ErrorCode.ALREADY_MEMBER);
        }
        BookMember member = existing.map(m -> {
            m.rejoin(invitation.getId(), now);
            return m;
        }).orElseGet(() -> bookMemberRepository.save(BookMember.invited(book, user, invitation.getId(), now)));
        invitation.accept(now);

        auditLogService.record(userId, book.getId(), "MEMBER_JOINED", "BOOK_MEMBER", member.getId(),
                Map.of("invitationId", invitation.getId(), "rejoined", existing.isPresent()));
        return BookResponse.of(book, member.getRole(), bookMemberRepository.countByBookIdAndStatus(book.getId(), MemberStatus.ACTIVE));
    }

    /** 거절은 지정 사용자 초대(USER)만 가능. 코드 초대는 수락하지 않으면 그만이다. */
    @Transactional
    public void decline(String rawCode, Long userId) {
        BookInvitation invitation = findVisible(
                invitationRepository.findByCodeForUpdate(InvitationCodeGenerator.normalize(rawCode)), userId);
        if (invitation.getInviteType() != InviteType.USER) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST, "코드 초대는 거절할 수 없습니다.");
        }
        requireUsable(invitation, clock.instant());
        invitation.decline(clock.instant());
    }

    @Transactional(readOnly = true)
    public List<ReceivedResponse> received(Long userId) {
        return invitationRepository.findReceivedPending(userId, clock.instant()).stream()
                .map(ReceivedResponse::from)
                .toList();
    }

    // ------------------------------------------------------------------ internals

    private User findInvitee(Book book, String email, Instant now) {
        if (email == null || email.isBlank()) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "초대할 사용자의 이메일을 입력해 주세요.");
        }
        // 이메일 인증 전 계정은 그 이메일의 주인인지 모르므로 찾지 않는다 (D-50)
        User invitee = userRepository.findByEmailAndDeletedAtIsNull(User.normalizeEmail(email))
                .filter(User::isActive)
                .filter(emailVerificationPolicy::isSatisfiedBy)
                .orElseThrow(() -> new BusinessException(ErrorCode.INVITEE_NOT_FOUND));
        boolean member = bookMemberRepository.findByBookIdAndUserId(book.getId(), invitee.getId())
                .filter(BookMember::isActive).isPresent();
        if (member) {
            throw new BusinessException(ErrorCode.ALREADY_MEMBER, "이미 이 가계부에 참여 중인 사용자입니다.");
        }
        if (invitationRepository.existsPendingForUser(book.getId(), invitee.getId(), now)) {
            throw new BusinessException(ErrorCode.ALREADY_INVITED);
        }
        return invitee;
    }

    /** 존재하지 않거나, 남에게 보낸 USER 초대면 404 */
    private static BookInvitation findVisible(Optional<BookInvitation> found, Long userId) {
        return found
                .filter(i -> i.getInviteType() == InviteType.CODE || i.getInviteeUser().getId().equals(userId))
                .orElseThrow(() -> new BusinessException(ErrorCode.INVITATION_NOT_FOUND));
    }

    /** 만료·회수·소진·응답 완료·가계부 삭제 → 410 */
    private static void requireUsable(BookInvitation invitation, Instant now) {
        if (!invitation.isUsable(now) || invitation.getBook().isDeleted()) {
            throw new BusinessException(ErrorCode.INVITATION_EXPIRED);
        }
    }

    private String newUniqueCode() {
        for (int attempt = 0; attempt < MAX_CODE_ATTEMPTS; attempt++) {
            String code = codeGenerator.generate();
            if (!invitationRepository.existsByCode(code)) {
                return code;
            }
        }
        throw new IllegalStateException("초대 코드 생성 실패: 충돌이 반복됨");
    }
}
