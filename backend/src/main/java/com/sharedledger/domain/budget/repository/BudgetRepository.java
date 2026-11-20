package com.sharedledger.domain.budget.repository;

import java.time.LocalDate;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.sharedledger.domain.budget.entity.Budget;

public interface BudgetRepository extends JpaRepository<Budget, Long> {

    @Query("select b from Budget b left join fetch b.category left join fetch b.member where b.book.id = :bookId and b.budgetMonth = :month")
    List<Budget> findByBookIdAndBudgetMonth(@Param("bookId") Long bookId, @Param("month") LocalDate budgetMonth);

    boolean existsByBookIdAndBudgetMonth(Long bookId, LocalDate budgetMonth);
}
