package com.sharedledger.global.util;

import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;

/** 서비스 기준 시간대. 거래일·예산월 등 "날짜"는 한국 시간 기준으로 판단한다 (DB 일시는 UTC). */
public final class AppTime {

    public static final ZoneId ZONE = ZoneId.of("Asia/Seoul");

    private AppTime() {
    }

    public static LocalDate today(Clock clock) {
        return LocalDate.now(clock.withZone(ZONE));
    }

    public static YearMonth thisMonth(Clock clock) {
        return YearMonth.from(today(clock));
    }
}
