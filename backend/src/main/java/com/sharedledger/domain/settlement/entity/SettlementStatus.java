package com.sharedledger.domain.settlement.entity;

/** 정산 상태. REQUESTED/COMPLETED 는 포함 거래를 잠근다 (D-05) */
public enum SettlementStatus {
    REQUESTED, COMPLETED, CANCELED
}
