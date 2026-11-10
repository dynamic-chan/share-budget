package com.sharedledger.domain.statistics.dto;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.List;

import com.sharedledger.domain.transaction.entity.TransactionType;

public final class StatisticsDtos {

    private StatisticsDtos() {
    }

    /** 수입·지출·수지 */
    public record Totals(BigDecimal income, BigDecimal expense, BigDecimal net) {
        public static Totals of(BigDecimal income, BigDecimal expense) {
            return new Totals(income, expense, income.subtract(expense));
        }
    }

    /**
     * 월별 통계 + 전월 대비. rate 는 백분율(소수 1자리), 전월이 0 이면 null.
     */
    public record MonthlyResponse(YearMonth month, Totals current, Totals previous,
                                  BigDecimal incomeDiff, BigDecimal expenseDiff,
                                  BigDecimal incomeRate, BigDecimal expenseRate) {
    }

    /** ratio: 해당 유형 합계 대비 백분율(소수 1자리) */
    public record CategoryStat(Long categoryId, String name, String color, BigDecimal amount, BigDecimal ratio, long count) {
    }

    public record CategoryResponse(YearMonth month, TransactionType type, BigDecimal total, List<CategoryStat> categories) {
    }

    /** 구성원별 결제액·부담액. balance = paid − burden (양수 = 받을 돈, 정산 전 참고값) */
    public record MemberStat(Long userId, String nickname, BigDecimal paid, BigDecimal burden, BigDecimal balance) {
    }

    public record MemberResponse(YearMonth month, List<MemberStat> members) {
    }

    public record MonthPoint(int month, BigDecimal income, BigDecimal expense) {
    }

    public record YearlyResponse(int year, List<MonthPoint> months, Totals total) {
    }
}
