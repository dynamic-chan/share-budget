package com.sharedledger.domain.settlement.entity;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import com.sharedledger.domain.transaction.entity.ShareType;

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
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 정산에 포함된 거래의 정산 시점 복사본 (원본 6-6).
 * 원본 거래가 이후 수정·삭제되어도 정산서는 이 값으로 재현한다.
 */
@Getter
@Entity
@Table(name = "settlement_transactions")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class SettlementTransaction {

    /** 부담 내역 한 줄 (JSONB 배열 원소) */
    public record ShareSnapshot(Long userId, BigDecimal ratio, BigDecimal amount) {
    }

    /** 스냅샷 생성 입력 */
    public record Snapshot(Long transactionId, String title, BigDecimal amount, LocalDate transactionDate,
                           Long payerId, String categoryName, ShareType shareType, List<ShareSnapshot> shares) {
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "settlement_id", nullable = false)
    private Settlement settlement;

    @Column(name = "transaction_id", nullable = false)
    private Long transactionId;

    @Column(nullable = false, length = 100)
    private String title;

    @Column(nullable = false, precision = 15, scale = 2)
    private BigDecimal amount;

    @Column(name = "transaction_date", nullable = false)
    private LocalDate transactionDate;

    @Column(name = "payer_id", nullable = false)
    private Long payerId;

    @Column(name = "category_name", length = 30)
    private String categoryName;

    @Enumerated(EnumType.STRING)
    @Column(name = "share_type", nullable = false, length = 20)
    private ShareType shareType;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, columnDefinition = "jsonb")
    private List<ShareSnapshot> shares;

    static SettlementTransaction of(Settlement settlement, Snapshot s) {
        SettlementTransaction tx = new SettlementTransaction();
        tx.settlement = settlement;
        tx.transactionId = s.transactionId();
        tx.title = s.title();
        tx.amount = s.amount();
        tx.transactionDate = s.transactionDate();
        tx.payerId = s.payerId();
        tx.categoryName = s.categoryName();
        tx.shareType = s.shareType();
        tx.shares = List.copyOf(s.shares());
        return tx;
    }
}
