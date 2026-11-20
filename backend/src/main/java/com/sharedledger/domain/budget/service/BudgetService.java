package com.sharedledger.domain.budget.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.YearMonth;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.sharedledger.domain.audit.service.AuditLogService;
import com.sharedledger.domain.book.entity.BookMember;
import com.sharedledger.domain.book.service.BookAccessService;
import com.sharedledger.domain.budget.dto.BudgetDtos.BudgetItem;
import com.sharedledger.domain.budget.dto.BudgetDtos.BudgetResponse;
import com.sharedledger.domain.budget.dto.BudgetDtos.CategoryBudget;
import com.sharedledger.domain.budget.dto.BudgetDtos.SaveRequest;
import com.sharedledger.domain.budget.entity.Budget;
import com.sharedledger.domain.budget.repository.BudgetRepository;
import com.sharedledger.domain.category.entity.Category;
import com.sharedledger.domain.category.service.CategoryService;
import com.sharedledger.domain.statistics.repository.StatisticsRepository;
import com.sharedledger.domain.statistics.repository.StatisticsRepository.CategorySum;
import com.sharedledger.domain.transaction.entity.TransactionType;
import com.sharedledger.global.error.BusinessException;
import com.sharedledger.global.error.ErrorCode;
import com.sharedledger.global.util.AppTime;
import com.sharedledger.global.util.MoneyUtils;

import lombok.RequiredArgsConstructor;

/**
 * 예산 (F05). 월 전체 예산 + 카테고리 예산. 설정은 ADMIN(개인 가계부는 본인), 조회는 구성원.
 * 사용액은 통계와 같은 범위로 계산한다 (공유 가계부 = 공유 지출만, D-03).
 */
@Service
@RequiredArgsConstructor
public class BudgetService {

    private static final BigDecimal HUNDRED = new BigDecimal("100");

    private final BudgetRepository budgetRepository;
    private final BookAccessService bookAccessService;
    private final CategoryService categoryService;
    private final StatisticsRepository statisticsRepository;
    private final AuditLogService auditLogService;
    private final Clock clock;

    @Transactional(readOnly = true)
    public BudgetResponse get(Long bookId, Long userId, YearMonth month) {
        bookAccessService.requireMember(bookId, userId);
        YearMonth target = month == null ? AppTime.thisMonth(clock) : month;
        return build(bookId, userId, target, budgetRepository.findByBookIdAndBudgetMonth(bookId, target.atDay(1)));
    }

    @Transactional
    public BudgetResponse save(Long bookId, Long userId, SaveRequest request) {
        BookMember admin = bookAccessService.requireAdmin(bookId, userId);
        YearMonth month = request.month();
        List<CategoryBudget> categories = request.categories() == null ? List.of() : request.categories();

        Set<Long> seen = new HashSet<>();
        Map<Long, Category> categoryById = new HashMap<>();
        for (CategoryBudget cb : categories) {
            if (!seen.add(cb.categoryId())) {
                throw new BusinessException(ErrorCode.INVALID_REQUEST, "같은 카테고리 예산이 중복되었습니다.");
            }
            categoryById.put(cb.categoryId(), categoryService.requireUsable(bookId, cb.categoryId(), TransactionType.EXPENSE));
        }

        List<Budget> existing = budgetRepository.findByBookIdAndBudgetMonth(bookId, month.atDay(1));
        Map<Long, Budget> byKey = existing.stream()
                .collect(Collectors.toMap(b -> b.isTotalBudget() ? 0L : b.getCategory().getId(), b -> b));

        // 월 전체 예산
        upsert(byKey.remove(0L), request.total(), () -> Budget.of(admin.getBook(), month, null, null, userId));
        // 카테고리 예산
        for (CategoryBudget cb : categories) {
            Category category = categoryById.get(cb.categoryId());
            upsert(byKey.remove(cb.categoryId()), cb.amount(), () -> Budget.of(admin.getBook(), month, category, null, userId));
        }
        // 요청에 없는 기존 카테고리 예산은 삭제
        budgetRepository.deleteAll(byKey.values());
        budgetRepository.flush();

        auditLogService.record(userId, bookId, "BUDGET_SAVED", "BUDGET", null, Map.of("month", month.toString()));
        return build(bookId, userId, month, budgetRepository.findByBookIdAndBudgetMonth(bookId, month.atDay(1)));
    }

    /** 이전 달 예산을 그대로 복사 (Q-03). 대상 월에 이미 예산이 있으면 409. */
    @Transactional
    public BudgetResponse copy(Long bookId, Long userId, YearMonth from, YearMonth to) {
        BookMember admin = bookAccessService.requireAdmin(bookId, userId);
        if (budgetRepository.existsByBookIdAndBudgetMonth(bookId, to.atDay(1))) {
            throw new BusinessException(ErrorCode.BUDGET_ALREADY_EXISTS);
        }
        List<Budget> source = budgetRepository.findByBookIdAndBudgetMonth(bookId, from.atDay(1));
        for (Budget b : source) {
            if (b.getCategory() == null || !b.getCategory().isDeleted()) {
                budgetRepository.save(Budget.of(admin.getBook(), to, b.getCategory(), b.getAmount(), userId));
            }
        }
        budgetRepository.flush();
        return build(bookId, userId, to, budgetRepository.findByBookIdAndBudgetMonth(bookId, to.atDay(1)));
    }

    @Transactional
    public void delete(Long bookId, Long budgetId, Long userId) {
        bookAccessService.requireAdmin(bookId, userId);
        Budget budget = budgetRepository.findById(budgetId)
                .filter(b -> b.getBook().getId().equals(bookId))
                .orElseThrow(() -> new BusinessException(ErrorCode.BUDGET_NOT_FOUND));
        budgetRepository.delete(budget);
    }

    // ------------------------------------------------------------------ internals

    private void upsert(Budget current, BigDecimal amount, java.util.function.Supplier<Budget> creator) {
        if (amount == null) {
            if (current != null) budgetRepository.delete(current);
            return;
        }
        BigDecimal won = requireWonOrZero(amount);
        if (current != null) {
            current.changeAmount(won);
        } else {
            Budget created = creator.get();
            created.changeAmount(won);
            budgetRepository.save(created);
        }
    }

    private BudgetResponse build(Long bookId, Long userId, YearMonth month, List<Budget> budgets) {
        List<CategorySum> spentByCategory = statisticsRepository.sumByCategory(bookId, userId, TransactionType.EXPENSE,
                month.atDay(1), month.atEndOfMonth());
        BigDecimal totalSpent = spentByCategory.stream().map(CategorySum::total).reduce(BigDecimal.ZERO, BigDecimal::add);
        // 최상위 카테고리 예산은 세부 항목 지출까지, 세부 항목 예산은 그 항목 지출만 (D-40)
        Map<Long, BigDecimal> leafSpent = spentByCategory.stream().filter(s -> s.categoryId() != null)
                .collect(Collectors.toMap(CategorySum::categoryId, CategorySum::total));
        Map<Long, BigDecimal> topSpent = spentByCategory.stream().filter(s -> s.topId() != null)
                .collect(Collectors.toMap(CategorySum::topId, CategorySum::total, BigDecimal::add));

        BudgetItem total = budgets.stream().filter(Budget::isTotalBudget).findFirst()
                .map(b -> item(b, null, null, null, totalSpent)).orElse(null);
        List<BudgetItem> categories = budgets.stream().filter(b -> !b.isTotalBudget())
                .sorted(java.util.Comparator.<Budget>comparingInt(b -> b.getCategory().top().getSortOrder())
                        .thenComparing(b -> b.getCategory().top().getId())
                        .thenComparing(b -> b.getCategory().isChild())
                        .thenComparingInt(b -> b.getCategory().getSortOrder()))
                .map(b -> item(b, b.getCategory().getId(), b.getCategory().label(), b.getCategory().displayColor(),
                        (b.getCategory().isChild() ? leafSpent : topSpent).getOrDefault(b.getCategory().getId(), BigDecimal.ZERO)))
                .toList();
        return new BudgetResponse(month, total, categories, totalSpent);
    }

    private static BudgetItem item(Budget b, Long categoryId, String name, String color, BigDecimal spent) {
        BigDecimal amount = b.getAmount();
        BigDecimal rate = amount.signum() == 0 ? null : spent.multiply(HUNDRED).divide(amount, 1, RoundingMode.HALF_UP);
        return new BudgetItem(b.getId(), categoryId, name, color, amount, spent, amount.subtract(spent), rate,
                spent.compareTo(amount) > 0);
    }

    private static BigDecimal requireWonOrZero(BigDecimal amount) {
        if (Objects.requireNonNull(amount).signum() == 0) return BigDecimal.ZERO;
        return MoneyUtils.requireWon(amount);
    }
}
