package com.sharedledger.domain.settlement.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import com.sharedledger.domain.settlement.entity.SettlementStatus;
import com.sharedledger.domain.transaction.entity.ShareType;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public final class SettlementDtos {

    private SettlementDtos() {
    }

    /** previousSettlementId: 취소한 정산을 다시 계산하는 경우 그 정산 id (이력 연결, D-06) */
    public record CreateRequest(@NotNull(message = "시작일을 입력해 주세요.") LocalDate from,
                                @NotNull(message = "종료일을 입력해 주세요.") LocalDate to,
                                Long previousSettlementId) {
    }

    public record CancelRequest(@Size(max = 255, message = "사유는 255자 이하로 입력해 주세요.") String reason) {
    }

    /** balance = paid − burden. 양수 = 받을 돈, 음수 = 보낼 돈 */
    public record MemberLine(Long userId, String nickname, BigDecimal paid, BigDecimal burden, BigDecimal balance) {
    }

    public record TransferLine(Long fromUserId, String fromNickname, Long toUserId, String toNickname, BigDecimal amount) {
    }

    public record PreviewResponse(LocalDate from, LocalDate to, BigDecimal totalAmount, int transactionCount,
                                  List<MemberLine> members, List<TransferLine> transfers) {
    }

    public record SummaryResponse(Long id, LocalDate from, LocalDate to, SettlementStatus status, BigDecimal totalAmount,
                                  String requesterNickname, Instant createdAt, Instant completedAt, Instant canceledAt) {
    }

    public record ShareLine(Long userId, String nickname, BigDecimal ratio, BigDecimal amount) {
    }

    /**
     * 정산 시점 스냅샷 (원본 거래가 이후 바뀌어도 그대로).
     * hidden: 원본 거래를 지금은 볼 수 없음(취소 뒤 "나만 보기"로 바뀌었거나 삭제됨) → 제목·카테고리를 비운다.
     * 금액·부담액은 정산 기록이라 그대로 둔다 (D-48)
     */
    public record TransactionLine(Long transactionId, String title, BigDecimal amount, LocalDate transactionDate,
                                  Long payerId, String payerNickname, String categoryName, ShareType shareType,
                                  List<ShareLine> shares, boolean hidden) {
    }

    /** canManage = 요청자 또는 ADMIN (완료·취소 가능 여부, 상태와 별개) */
    public record DetailResponse(Long id, Long bookId, LocalDate from, LocalDate to, SettlementStatus status,
                                 BigDecimal totalAmount, Long requesterId, String requesterNickname,
                                 Long previousSettlementId, Instant createdAt, Instant completedAt, Instant canceledAt,
                                 String cancelReason, boolean canManage, List<MemberLine> members,
                                 List<TransferLine> transfers, List<TransactionLine> transactions) {
    }
}
