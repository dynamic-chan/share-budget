package com.sharedledger.domain.dashboard.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

import com.sharedledger.domain.statistics.dto.StatisticsDtos.CategoryStat;
import com.sharedledger.domain.transaction.entity.TransactionType;
import com.sharedledger.domain.transaction.entity.Visibility;

/**
 * 통합 대시보드 (F12, D-18).
 * 개인 영역과 공유 가계부별 영역을 분리해서 내려주며, 서로 다른 가계부 금액을 합산한 필드는 두지 않는다.
 */
public record DashboardResponse(YearMonth month, PersonalArea personal, List<SharedBookCard> sharedBooks,
                                List<RecentTransaction> recentTransactions) {

    /** 개인 가계부: 이번 달 수입·지출·수지 + 지출 상위 카테고리 */
    public record PersonalArea(Long bookId, String name, BigDecimal income, BigDecimal expense, BigDecimal net,
                               List<CategoryStat> topCategories) {
    }

    /**
     * 공유 가계부 하나: 공유 거래 기준 합계 + 내 결제액·부담액.
     * myPrivateIncome/Expense = 합계에서 빠진 내 '나만 보기' 거래 (본인에게만 내려가는 안내용 값, D-28)
     */
    public record SharedBookCard(Long bookId, String name, String color, long memberCount,
                                 BigDecimal income, BigDecimal expense, BigDecimal net,
                                 BigDecimal myPaid, BigDecimal myBurden,
                                 BigDecimal myPrivateIncome, BigDecimal myPrivateExpense) {
    }

    /** 최근 거래 (내가 볼 수 있는 거래, 가계부 이름 포함) */
    public record RecentTransaction(Long id, Long bookId, String bookName, TransactionType type, Visibility visibility,
                                    String title, BigDecimal amount, LocalDate transactionDate, String categoryName) {
    }
}
