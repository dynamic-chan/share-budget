package com.sharedledger.domain.settlement.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.sharedledger.domain.audit.service.AuditLogService;
import com.sharedledger.domain.book.entity.BookMember;
import com.sharedledger.domain.book.service.BookAccessService;
import com.sharedledger.domain.settlement.dto.SettlementDtos.CreateRequest;
import com.sharedledger.domain.settlement.dto.SettlementDtos.DetailResponse;
import com.sharedledger.domain.settlement.dto.SettlementDtos.MemberLine;
import com.sharedledger.domain.settlement.dto.SettlementDtos.PreviewResponse;
import com.sharedledger.domain.settlement.dto.SettlementDtos.ShareLine;
import com.sharedledger.domain.settlement.dto.SettlementDtos.SummaryResponse;
import com.sharedledger.domain.settlement.dto.SettlementDtos.TransactionLine;
import com.sharedledger.domain.settlement.dto.SettlementDtos.TransferLine;
import com.sharedledger.domain.settlement.entity.Settlement;
import com.sharedledger.domain.settlement.entity.SettlementStatus;
import com.sharedledger.domain.settlement.entity.SettlementTransaction;
import com.sharedledger.domain.settlement.repository.SettlementRepository;
import com.sharedledger.domain.settlement.service.SettlementCalculator.Entry;
import com.sharedledger.domain.settlement.service.SettlementCalculator.Result;
import com.sharedledger.domain.settlement.service.SettlementCalculator.Share;
import com.sharedledger.domain.transaction.entity.Transaction;
import com.sharedledger.domain.transaction.repository.TransactionRepository;
import com.sharedledger.domain.user.entity.User;
import com.sharedledger.domain.user.repository.UserRepository;
import com.sharedledger.global.error.BusinessException;
import com.sharedledger.global.error.ErrorCode;
import com.sharedledger.global.response.PageResponse;

import lombok.RequiredArgsConstructor;

/**
 * 정산 (F07).
 * <ul>
 *   <li>대상: 기간 내 미정산 BOOK 지출 (PRIVATE·수입 제외, D-03·D-19)</li>
 *   <li>생성: 대상 거래 잠금(FOR UPDATE) → 계산 → 구성원 집계·송금 항목·거래 스냅샷 저장 → 거래에 settlement_id 설정. 한 트랜잭션</li>
 *   <li>완료·취소: 요청자 또는 ADMIN. 취소 시 거래 잠금 해제, 기록은 보존 (D-05, D-06)</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
public class SettlementService {

    private static final long MAX_RANGE_DAYS = 366;

    private final SettlementRepository settlementRepository;
    private final TransactionRepository transactionRepository;
    private final UserRepository userRepository;
    private final BookAccessService bookAccessService;
    private final AuditLogService auditLogService;
    private final Clock clock;

    @Transactional(readOnly = true)
    public PreviewResponse preview(Long bookId, Long userId, LocalDate from, LocalDate to) {
        BookMember me = bookAccessService.requireMember(bookId, userId);
        BookAccessService.requireShared(me.getBook());
        validateRange(from, to);
        List<Transaction> txs = transactionRepository.findSettleable(bookId, from, to);
        Result result = SettlementCalculator.calculate(entries(txs));
        Map<Long, String> names = nicknames(result.members().stream().map(SettlementCalculator.MemberBalance::userId).toList());
        return new PreviewResponse(from, to, result.total(), txs.size(), memberLines(result, names), transferLines(result, names));
    }

    @Transactional
    public DetailResponse create(Long bookId, Long userId, CreateRequest request) {
        BookMember me = bookAccessService.requireMember(bookId, userId);
        BookAccessService.requireShared(me.getBook());
        validateRange(request.from(), request.to());
        if (request.previousSettlementId() != null) {
            settlementRepository.findInBook(bookId, request.previousSettlementId())
                    .filter(prev -> prev.getStatus() == SettlementStatus.CANCELED)
                    .orElseThrow(() -> new BusinessException(ErrorCode.INVALID_REQUEST, "다시 계산할 수 있는 건 취소된 정산뿐입니다."));
        }

        List<Transaction> txs = transactionRepository.findSettleableForUpdate(bookId, request.from(), request.to());
        if (txs.isEmpty()) {
            throw new BusinessException(ErrorCode.NOTHING_TO_SETTLE);
        }
        Result result = SettlementCalculator.calculate(entries(txs));

        Settlement settlement = Settlement.request(me.getBook(), me.getUser(), request.from(), request.to(),
                result.total(), request.previousSettlementId());
        result.members().forEach(m -> settlement.addMember(m.userId(), m.paid(), m.burden()));
        result.transfers().forEach(t -> settlement.addItem(t.fromUserId(), t.toUserId(), t.amount()));
        txs.forEach(t -> settlement.addTransactionSnapshot(snapshot(t)));
        settlementRepository.saveAndFlush(settlement);

        txs.forEach(t -> t.lockBy(settlement.getId()));   // 정산에 포함된 거래 잠금 (D-05)
        auditLogService.record(userId, bookId, "SETTLEMENT_REQUESTED", "SETTLEMENT", settlement.getId(),
                Map.of("transactions", txs.size(), "total", result.total().toPlainString()));
        return detail(settlement, me);
    }

    @Transactional(readOnly = true)
    public PageResponse<SummaryResponse> list(Long bookId, Long userId, int page, int size) {
        bookAccessService.requireMember(bookId, userId);
        var pageable = PageRequest.of(Math.max(page, 0), Math.clamp(size, 1, 50), Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id")));
        return PageResponse.from(settlementRepository.findByBookId(bookId, pageable), s -> new SummaryResponse(
                s.getId(), s.getPeriodStart(), s.getPeriodEnd(), s.getStatus(), s.getTotalAmount(),
                s.getRequester().getNickname(), s.getCreatedAt(), s.getCompletedAt(), s.getCanceledAt()));
    }

    @Transactional(readOnly = true)
    public DetailResponse get(Long bookId, Long settlementId, Long userId) {
        BookMember me = bookAccessService.requireMember(bookId, userId);
        return detail(find(bookId, settlementId), me);
    }

    @Transactional
    public DetailResponse complete(Long bookId, Long settlementId, Long userId) {
        BookMember me = bookAccessService.requireMember(bookId, userId);
        Settlement settlement = findForUpdate(bookId, settlementId);
        requireManager(settlement, me);
        if (!settlement.complete(userId, clock.instant())) {
            throw new BusinessException(ErrorCode.INVALID_SETTLEMENT_STATUS, "요청 상태인 정산만 완료할 수 있습니다.");
        }
        auditLogService.record(userId, bookId, "SETTLEMENT_COMPLETED", "SETTLEMENT", settlementId, Map.of());
        return detail(settlement, me);
    }

    /** 취소: 거래 잠금 해제. 구성원 집계·송금 항목·스냅샷은 이력으로 남는다 (D-06) */
    @Transactional
    public DetailResponse cancel(Long bookId, Long settlementId, Long userId, String reason) {
        BookMember me = bookAccessService.requireMember(bookId, userId);
        Settlement settlement = findForUpdate(bookId, settlementId);
        requireManager(settlement, me);
        String trimmed = reason == null || reason.isBlank() ? null : reason.trim();
        if (!settlement.cancel(userId, trimmed, clock.instant())) {
            throw new BusinessException(ErrorCode.INVALID_SETTLEMENT_STATUS, "이미 취소된 정산입니다.");
        }
        settlementRepository.flush();
        int unlocked = transactionRepository.unlockBySettlement(settlementId);
        auditLogService.record(userId, bookId, "SETTLEMENT_CANCELED", "SETTLEMENT", settlementId,
                Map.of("unlockedTransactions", unlocked));
        return detail(find(bookId, settlementId), bookAccessService.requireMember(bookId, userId));
    }

    // ------------------------------------------------------------------ internals

    private static List<Entry> entries(List<Transaction> txs) {
        return txs.stream()
                .map(t -> new Entry(t.getPayer().getId(), t.getAmount(),
                        t.getShares().stream().map(s -> new Share(s.getUser().getId(), s.getShareAmount())).toList()))
                .toList();
    }

    private static SettlementTransaction.Snapshot snapshot(Transaction t) {
        return new SettlementTransaction.Snapshot(t.getId(), t.getTitle(), t.getAmount(), t.getTransactionDate(),
                t.getPayer().getId(), t.getCategory() == null ? null : snapshotLabel(t.getCategory()), t.getShareType(),
                t.getShares().stream()
                        .map(s -> new SettlementTransaction.ShareSnapshot(s.getUser().getId(), s.getShareRatio(), s.getShareAmount()))
                        .toList());
    }

    private DetailResponse detail(Settlement s, BookMember me) {
        Set<Long> userIds = new HashSet<>();
        s.getMembers().forEach(m -> userIds.add(m.getUserId()));
        s.getTransactions().forEach(t -> {
            userIds.add(t.getPayerId());
            t.getShares().forEach(sh -> userIds.add(sh.userId()));
        });
        Map<Long, String> names = nicknames(userIds);

        List<MemberLine> members = s.getMembers().stream()
                .map(m -> new MemberLine(m.getUserId(), names.get(m.getUserId()), m.getPaidAmount(), m.getBurdenAmount(), m.getBalance()))
                .toList();
        List<TransferLine> transfers = s.getItems().stream()
                .map(i -> new TransferLine(i.getFromUserId(), names.get(i.getFromUserId()), i.getToUserId(), names.get(i.getToUserId()), i.getAmount()))
                .toList();
        // 취소된 정산은 거래 잠금이 풀려 이후 "나만 보기"로 바뀌거나 삭제될 수 있다 → 지금 볼 수 없는 거래는 제목·카테고리를 가린다
        Set<Long> visible = s.getTransactions().isEmpty() ? Set.of() : new HashSet<>(transactionRepository.findVisibleIds(
                s.getBook().getId(), s.getTransactions().stream().map(SettlementTransaction::getTransactionId).toList(),
                me.getUser().getId()));
        List<TransactionLine> transactions = s.getTransactions().stream()
                .sorted((a, b) -> a.getTransactionDate().compareTo(b.getTransactionDate()))
                .map(t -> {
                    boolean hidden = !visible.contains(t.getTransactionId());
                    return new TransactionLine(t.getTransactionId(), hidden ? null : t.getTitle(), t.getAmount(), t.getTransactionDate(),
                            t.getPayerId(), names.get(t.getPayerId()), hidden ? null : t.getCategoryName(), t.getShareType(),
                            t.getShares().stream().map(sh -> new ShareLine(sh.userId(), names.get(sh.userId()), sh.ratio(), sh.amount())).toList(),
                            hidden);
                })
                .toList();

        return new DetailResponse(s.getId(), s.getBook().getId(), s.getPeriodStart(), s.getPeriodEnd(), s.getStatus(),
                s.getTotalAmount(), s.getRequester().getId(), s.getRequester().getNickname(), s.getPreviousSettlementId(),
                s.getCreatedAt(), s.getCompletedAt(), s.getCanceledAt(), s.getCancelReason(), isManager(s, me),
                members, transfers, transactions);
    }

    private static List<MemberLine> memberLines(Result result, Map<Long, String> names) {
        return result.members().stream()
                .map(m -> new MemberLine(m.userId(), names.get(m.userId()), m.paid(), m.burden(), m.balance()))
                .toList();
    }

    private static List<TransferLine> transferLines(Result result, Map<Long, String> names) {
        return result.transfers().stream()
                .map(t -> new TransferLine(t.fromUserId(), names.get(t.fromUserId()), t.toUserId(), names.get(t.toUserId()), t.amount()))
                .toList();
    }

    /** 탈퇴한 사용자는 익명화된 닉네임("탈퇴한 사용자")으로 표시된다 */
    private Map<Long, String> nicknames(Collection<Long> userIds) {
        return userRepository.findAllById(userIds).stream().collect(Collectors.toMap(User::getId, User::getNickname, (a, b) -> a));
    }

    private Settlement find(Long bookId, Long id) {
        return settlementRepository.findInBook(bookId, id)
                .orElseThrow(() -> new BusinessException(ErrorCode.SETTLEMENT_NOT_FOUND));
    }

    private Settlement findForUpdate(Long bookId, Long id) {
        return settlementRepository.findInBookForUpdate(bookId, id)
                .orElseThrow(() -> new BusinessException(ErrorCode.SETTLEMENT_NOT_FOUND));
    }

    private static boolean isManager(Settlement s, BookMember me) {
        return s.getRequester().getId().equals(me.getUser().getId()) || me.isAdmin();
    }

    private static void requireManager(Settlement s, BookMember me) {
        if (!isManager(s, me)) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "정산 요청자 또는 관리자만 처리할 수 있습니다.");
        }
    }

    private static void validateRange(LocalDate from, LocalDate to) {
        if (from == null || to == null || from.isAfter(to) || ChronoUnit.DAYS.between(from, to) > MAX_RANGE_DAYS) {
            throw new BusinessException(ErrorCode.INVALID_DATE_RANGE);
        }
    }


    /** 정산 스냅샷의 카테고리 이름 (세부 항목은 "상위 › 세부", 컬럼 길이 30자) */
    private static String snapshotLabel(com.sharedledger.domain.category.entity.Category category) {
        String label = category.label();
        return label.length() <= 30 ? label : label.substring(0, 30);
    }
}
