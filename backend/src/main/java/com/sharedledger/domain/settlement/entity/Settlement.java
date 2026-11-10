package com.sharedledger.domain.settlement.entity;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import com.sharedledger.domain.book.entity.Book;
import com.sharedledger.domain.user.entity.User;
import com.sharedledger.global.entity.BaseTimeEntity;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 정산 헤더. 삭제하지 않고 상태 전이(REQUESTED → COMPLETED / CANCELED)로 이력을 보존한다 (D-06).
 * 구성원 집계·송금 지시·거래 스냅샷은 생성 시점에 함께 저장되고 이후 바뀌지 않는다.
 * 상태 전이 규칙과 오류 코드는 STEP 7 에서 서비스와 함께 추가한다.
 */
@Getter
@Entity
@Table(name = "settlements")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Settlement extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "book_id", nullable = false)
    private Book book;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "requester_id", nullable = false)
    private User requester;

    @Column(name = "period_start", nullable = false)
    private LocalDate periodStart;

    @Column(name = "period_end", nullable = false)
    private LocalDate periodEnd;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private SettlementStatus status;

    @Column(name = "total_amount", nullable = false, precision = 15, scale = 2)
    private BigDecimal totalAmount;

    @Column(name = "previous_settlement_id")
    private Long previousSettlementId;

    @Column(name = "completed_at")
    private Instant completedAt;

    @Column(name = "completed_by")
    private Long completedBy;

    @Column(name = "canceled_at")
    private Instant canceledAt;

    @Column(name = "canceled_by")
    private Long canceledBy;

    @Column(name = "cancel_reason", length = 255)
    private String cancelReason;

    @Version
    @Column(nullable = false)
    private Long version;

    @OneToMany(mappedBy = "settlement", cascade = CascadeType.ALL)
    private List<SettlementMember> members = new ArrayList<>();

    @OneToMany(mappedBy = "settlement", cascade = CascadeType.ALL)
    private List<SettlementItem> items = new ArrayList<>();

    @OneToMany(mappedBy = "settlement", cascade = CascadeType.ALL)
    private List<SettlementTransaction> transactions = new ArrayList<>();

    public static Settlement request(Book book, User requester, LocalDate periodStart, LocalDate periodEnd,
                                     BigDecimal totalAmount, Long previousSettlementId) {
        Settlement settlement = new Settlement();
        settlement.book = book;
        settlement.requester = requester;
        settlement.periodStart = periodStart;
        settlement.periodEnd = periodEnd;
        settlement.status = SettlementStatus.REQUESTED;
        settlement.totalAmount = totalAmount;
        settlement.previousSettlementId = previousSettlementId;
        return settlement;
    }

    public void addMember(Long userId, BigDecimal paidAmount, BigDecimal burdenAmount) {
        members.add(SettlementMember.of(this, userId, paidAmount, burdenAmount));
    }

    public void addItem(Long fromUserId, Long toUserId, BigDecimal amount) {
        items.add(SettlementItem.of(this, fromUserId, toUserId, amount));
    }

    public void addTransactionSnapshot(SettlementTransaction.Snapshot snapshot) {
        transactions.add(SettlementTransaction.of(this, snapshot));
    }

    public List<SettlementMember> getMembers() {
        return Collections.unmodifiableList(members);
    }

    public List<SettlementItem> getItems() {
        return Collections.unmodifiableList(items);
    }

    public List<SettlementTransaction> getTransactions() {
        return Collections.unmodifiableList(transactions);
    }

    /** 포함 거래를 잠그는 상태인지 (D-05) */
    public boolean locksTransactions() {
        return status == SettlementStatus.REQUESTED || status == SettlementStatus.COMPLETED;
    }

    /** REQUESTED → COMPLETED. 다른 상태면 false (호출자가 오류 처리) */
    public boolean complete(Long userId, Instant now) {
        if (status != SettlementStatus.REQUESTED) return false;
        this.status = SettlementStatus.COMPLETED;
        this.completedBy = userId;
        this.completedAt = now;
        return true;
    }

    /** REQUESTED·COMPLETED → CANCELED. 스냅샷·송금 항목은 이력으로 남는다 (D-06) */
    public boolean cancel(Long userId, String reason, Instant now) {
        if (!locksTransactions()) return false;
        this.status = SettlementStatus.CANCELED;
        this.canceledBy = userId;
        this.canceledAt = now;
        this.cancelReason = reason;
        return true;
    }
}
