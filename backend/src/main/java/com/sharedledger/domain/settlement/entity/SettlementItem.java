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

/** 정산 상세 = 송금 지시: fromUser 가 toUser 에게 amount 를 보낸다 (D-07 상계 결과). */
@Getter
@Entity
@Table(name = "settlement_items")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class SettlementItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "settlement_id", nullable = false)
    private Settlement settlement;

    @Column(name = "from_user_id", nullable = false)
    private Long fromUserId;

    @Column(name = "to_user_id", nullable = false)
    private Long toUserId;

    @Column(nullable = false, precision = 15, scale = 2)
    private BigDecimal amount;

    static SettlementItem of(Settlement settlement, Long fromUserId, Long toUserId, BigDecimal amount) {
        SettlementItem item = new SettlementItem();
        item.settlement = settlement;
        item.fromUserId = fromUserId;
        item.toUserId = toUserId;
        item.amount = amount;
        return item;
    }
}
