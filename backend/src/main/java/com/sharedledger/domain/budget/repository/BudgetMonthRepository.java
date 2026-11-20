package com.sharedledger.domain.budget.repository;

import java.time.LocalDate;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.sharedledger.domain.budget.entity.BudgetMonth;

public interface BudgetMonthRepository extends JpaRepository<BudgetMonth, BudgetMonth.Key> {

    /** 이 달 또는 그 이전에 가장 최근 예산을 정한 달 (이어받을 예산) */
    Optional<BudgetMonth> findFirstByBookIdAndBudgetMonthLessThanEqualOrderByBudgetMonthDesc(Long bookId, LocalDate month);
}
