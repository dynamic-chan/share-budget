package com.sharedledger.domain.settlement.entity;

import java.math.BigDecimal;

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

/** 정산 시점의 구성원별 결제액·부담액·잔액. 잔액 = 결제액 − 부담액 (양수 = 받을 돈). */
@Getter
@Entity
@Table(name = "settlement_members")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class SettlementMember {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "settlement_id", nullable = false)
    private Settlement settlement;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "paid_amount", nullable = false, precision = 15, scale = 2)
    private BigDecimal paidAmount;

    @Column(name = "burden_amount", nullable = false, precision = 15, scale = 2)
    private BigDecimal burdenAmount;

    @Column(nullable = false, precision = 15, scale = 2)
    private BigDecimal balance;

    static SettlementMember of(Settlement settlement, Long userId, BigDecimal paidAmount, BigDecimal burdenAmount) {
        SettlementMember member = new SettlementMember();
        member.settlement = settlement;
        member.userId = userId;
        member.paidAmount = paidAmount;
        member.burdenAmount = burdenAmount;
        member.balance = paidAmount.subtract(burdenAmount);
        return member;
    }
}
