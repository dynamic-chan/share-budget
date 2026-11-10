package com.sharedledger.domain.transaction.entity;

import java.math.BigDecimal;

import com.sharedledger.domain.user.entity.User;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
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

/** 지출의 부담자별 최종 부담액 (원본 6-4). 거래(애그리거트 루트)를 통해서만 생성·삭제한다. */
@Getter
@Entity
@Table(name = "transaction_shares")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class TransactionShare {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "transaction_id", nullable = false)
    private Transaction transaction;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    /** RATIO 방식일 때 백분율(0~100), 그 외 null */
    @Column(name = "share_ratio", precision = 7, scale = 4)
    private BigDecimal shareRatio;

    @Column(name = "share_amount", nullable = false, precision = 15, scale = 2)
    private BigDecimal shareAmount;

    static TransactionShare of(Transaction transaction, User user, BigDecimal ratio, BigDecimal amount) {
        TransactionShare share = new TransactionShare();
        share.transaction = transaction;
        share.user = user;
        share.shareRatio = ratio;
        share.shareAmount = amount;
        return share;
    }
}
