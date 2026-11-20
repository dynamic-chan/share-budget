package com.sharedledger.domain.budget.entity;

import java.io.Serializable;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 예산을 직접 정한 달 (D-41). 이 표에 없는 달은 그 이전 가장 최근에 정한 달의 예산을 이어받는다.
 * 예산 행 없이 이 표에만 있으면 "이 달부터 예산 없음" 이다.
 */
@Getter
@Entity
@Table(name = "budget_months")
@IdClass(BudgetMonth.Key.class)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class BudgetMonth {

    @Id
    @Column(name = "book_id")
    private Long bookId;

    /** 해당 월의 1일 */
    @Id
    @Column(name = "budget_month")
    private LocalDate budgetMonth;

    @Column(name = "set_by", nullable = false)
    private Long setBy;

    @Column(name = "set_at", nullable = false)
    private Instant setAt;

    public static BudgetMonth of(Long bookId, YearMonth month, Long setBy, Instant now) {
        BudgetMonth budgetMonth = new BudgetMonth();
        budgetMonth.bookId = bookId;
        budgetMonth.budgetMonth = month.atDay(1);
        budgetMonth.setBy = setBy;
        budgetMonth.setAt = now;
        return budgetMonth;
    }

    public YearMonth getMonth() {
        return YearMonth.from(budgetMonth);
    }

    public void touch(Long userId, Instant now) {
        this.setBy = userId;
        this.setAt = now;
    }

    @EqualsAndHashCode
    @NoArgsConstructor
    public static class Key implements Serializable {
        private Long bookId;
        private LocalDate budgetMonth;

        public Key(Long bookId, LocalDate budgetMonth) {
            this.bookId = bookId;
            this.budgetMonth = budgetMonth;
        }
    }
}
