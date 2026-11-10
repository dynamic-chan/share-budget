package com.sharedledger.global.util;

import java.math.BigDecimal;

import com.sharedledger.global.error.BusinessException;
import com.sharedledger.global.error.ErrorCode;

/** 금액 규칙 (D-11: MVP 는 KRW 원 단위, Q-06: 1회 최대 10억 원) */
public final class MoneyUtils {

    public static final BigDecimal MAX_AMOUNT = new BigDecimal("1000000000");

    private MoneyUtils() {
    }

    /** 1원 이상 10억 이하의 정수(원 단위)인지 검증하고 scale 0 으로 정규화한다. */
    public static BigDecimal requireWon(BigDecimal amount) {
        if (amount == null || amount.signum() <= 0 || amount.compareTo(MAX_AMOUNT) > 0 || !isWhole(amount)) {
            throw new BusinessException(ErrorCode.INVALID_AMOUNT);
        }
        return amount.setScale(0);
    }

    public static boolean isWhole(BigDecimal value) {
        return value.signum() == 0 || value.stripTrailingZeros().scale() <= 0;
    }

    public static BigDecimal nullToZero(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }
}
