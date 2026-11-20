package com.sharedledger.domain.budget.entity;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;

import com.sharedledger.domain.book.entity.Book;
import com.sharedledger.domain.category.entity.Category;
import com.sharedledger.domain.user.entity.User;
import com.sharedledger.global.entity.BaseTimeEntity;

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

/**
 * 월 예산. category·member 가 모두 null 이면 월 전체 예산, category 가 있으면 카테고리 예산,
 * member 가 있으면 구성원별 예산(공유 가계부, 그 달 부담액 기준, D-41). (book, 월, 카테고리, 구성원) 조합은 유일하다.
 */
@Getter
@Entity
@Table(name = "budgets")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Budget extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "book_id", nullable = false)
    private Book book;

    /** 해당 월의 1일 */
    @Column(name = "budget_month", nullable = false)
    private LocalDate budgetMonth;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "category_id")
    private Category category;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "member_id")
    private User member;

    @Column(nullable = false, precision = 15, scale = 2)
    private BigDecimal amount;

    @Column(name = "created_by", nullable = false)
    private Long createdBy;

    public static Budget of(Book book, YearMonth month, Category category, BigDecimal amount, Long createdBy) {
        Budget budget = new Budget();
        budget.book = book;
        budget.budgetMonth = month.atDay(1);
        budget.category = category;
        budget.amount = amount;
        budget.createdBy = createdBy;
        return budget;
    }

    /** 구성원별 예산 (D-41) */
    public static Budget forMember(Book book, YearMonth month, User member, Long createdBy) {
        Budget budget = of(book, month, null, null, createdBy);
        budget.member = member;
        return budget;
    }

    public YearMonth getMonth() {
        return YearMonth.from(budgetMonth);
    }

    public boolean isTotalBudget() {
        return category == null && member == null;
    }

    public boolean isMemberBudget() {
        return member != null;
    }

    public boolean isCategoryBudget() {
        return category != null;
    }

    public void changeAmount(BigDecimal amount) {
        this.amount = amount;
    }
}
