package com.sharedledger.domain.budget.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.sharedledger.domain.audit.service.AuditLogService;
import com.sharedledger.domain.book.entity.BookMember;
import com.sharedledger.domain.book.repository.BookMemberRepository;
import com.sharedledger.domain.book.service.BookAccessService;
import com.sharedledger.domain.budget.dto.BudgetDtos.BudgetItem;
import com.sharedledger.domain.budget.dto.BudgetDtos.BudgetResponse;
import com.sharedledger.domain.budget.dto.BudgetDtos.CategoryBudget;
import com.sharedledger.domain.budget.dto.BudgetDtos.MemberBudget;
import com.sharedledger.domain.budget.dto.BudgetDtos.SaveRequest;
import com.sharedledger.domain.budget.dto.BudgetDtos.SpentPart;
import com.sharedledger.domain.budget.entity.Budget;
import com.sharedledger.domain.budget.entity.BudgetMonth;
import com.sharedledger.domain.budget.repository.BudgetMonthRepository;
import com.sharedledger.domain.budget.repository.BudgetRepository;
import com.sharedledger.domain.category.entity.Category;
import com.sharedledger.domain.category.service.CategoryService;
import com.sharedledger.domain.statistics.repository.StatisticsRepository;
import com.sharedledger.domain.statistics.repository.StatisticsRepository.CategorySum;
import com.sharedledger.domain.statistics.repository.StatisticsRepository.UserSum;
import com.sharedledger.domain.transaction.entity.TransactionType;
import com.sharedledger.domain.user.entity.User;
import com.sharedledger.global.error.BusinessException;
import com.sharedledger.global.error.ErrorCode;
import com.sharedledger.global.util.AppTime;
import com.sharedledger.global.util.MoneyUtils;

import lombok.RequiredArgsConstructor;

/**
 * 예산 (F05, D-41). 월 전체 예산 + 카테고리(세부 항목 포함) 예산 + 구성원별 예산(공유 가계부, 부담액 기준).
 * 설정은 ADMIN(개인 가계부는 본인), 조회는 구성원.
 * 사용액은 통계와 같은 범위로 계산한다 (공유 가계부 = 공유 지출만, D-03·D-28).
 * <p>
 * 예산을 직접 정한 달({@link BudgetMonth})부터 다음에 정한 달 전까지 같은 예산이 이어진다.
 */
@Service
@RequiredArgsConstructor
public class BudgetService {

    private static final BigDecimal HUNDRED = new BigDecimal("100");

    private final BudgetRepository budgetRepository;
    private final BudgetMonthRepository budgetMonthRepository;
    private final BookMemberRepository bookMemberRepository;
    private final BookAccessService bookAccessService;
    private final CategoryService categoryService;
    private final StatisticsRepository statisticsRepository;
    private final AuditLogService auditLogService;
    private final Clock clock;

    @Transactional(readOnly = true)
    public BudgetResponse get(Long bookId, Long userId, YearMonth month) {
        bookAccessService.requireMember(bookId, userId);
        YearMonth target = month == null ? AppTime.thisMonth(clock) : month;
        return resolveAndBuild(bookId, userId, target);
    }

    @Transactional
    public BudgetResponse save(Long bookId, Long userId, SaveRequest request) {
        BookMember admin = bookAccessService.requireAdmin(bookId, userId);
        YearMonth month = request.month();
        List<CategoryBudget> categories = request.categories() == null ? List.of() : request.categories();
        List<MemberBudget> members = request.members() == null ? List.of() : request.members();

        Map<Long, Category> categoryById = new HashMap<>();
        Map<Long, BigDecimal> categoryAmounts = new LinkedHashMap<>();
        for (CategoryBudget cb : categories) {
            if (categoryAmounts.put(cb.categoryId(), requireWonOrZero(cb.amount())) != null) {
                throw new BusinessException(ErrorCode.INVALID_REQUEST, "같은 카테고리 예산이 중복되었습니다.");
            }
            categoryById.put(cb.categoryId(), categoryService.requireUsable(bookId, cb.categoryId(), TransactionType.EXPENSE));
        }
        BigDecimal total = linkAmounts(categoryById, categoryAmounts,
                request.total() == null ? null : requireWonOrZero(request.total()));
        Map<Long, User> memberById = new HashMap<>();
        if (!members.isEmpty()) {
            BookAccessService.requireShared(admin.getBook());
            for (MemberBudget mb : members) {
                User member = bookMemberRepository.findByBookIdAndUserId(bookId, mb.userId())
                        .filter(BookMember::isActive)
                        .map(BookMember::getUser)
                        .orElseThrow(() -> new BusinessException(ErrorCode.INVALID_REQUEST, "이 가계부 구성원에게만 예산을 정할 수 있어요."));
                if (memberById.put(mb.userId(), member) != null) {
                    throw new BusinessException(ErrorCode.INVALID_REQUEST, "같은 구성원 예산이 중복되었습니다.");
                }
            }
        }

        List<Budget> existing = budgetRepository.findByBookIdAndBudgetMonth(bookId, month.atDay(1));
        Budget currentTotal = existing.stream().filter(Budget::isTotalBudget).findFirst().orElse(null);
        Map<Long, Budget> currentCategories = existing.stream().filter(Budget::isCategoryBudget)
                .collect(Collectors.toMap(b -> b.getCategory().getId(), b -> b));
        Map<Long, Budget> currentMembers = existing.stream().filter(Budget::isMemberBudget)
                .collect(Collectors.toMap(b -> b.getMember().getId(), b -> b));

        // 월 전체 예산
        upsert(currentTotal, total, () -> Budget.of(admin.getBook(), month, null, null, userId));
        // 카테고리 예산
        categoryAmounts.forEach((categoryId, amount) -> {
            Category category = categoryById.get(categoryId);
            upsert(currentCategories.remove(categoryId), amount, () -> Budget.of(admin.getBook(), month, category, null, userId));
        });
        // 구성원별 예산
        for (MemberBudget mb : members) {
            User member = memberById.get(mb.userId());
            upsert(currentMembers.remove(mb.userId()), mb.amount(), () -> Budget.forMember(admin.getBook(), month, member, userId));
        }
        // 요청에 없는 기존 예산은 삭제
        budgetRepository.deleteAll(currentCategories.values());
        budgetRepository.deleteAll(currentMembers.values());
        markMonth(bookId, month, userId);
        budgetRepository.flush();

        auditLogService.record(userId, bookId, "BUDGET_SAVED", "BUDGET", null, Map.of("month", month.toString()));
        return build(bookId, userId, month, month, budgetRepository.findByBookIdAndBudgetMonth(bookId, month.atDay(1)));
    }

    /**
     * 이 달에 직접 정한 예산을 지우고 이전 달 예산을 다시 이어받는다 (D-41).
     * 이전에 정한 달이 없으면 예산 없음이 된다.
     */
    @Transactional
    public BudgetResponse reset(Long bookId, Long userId, YearMonth month) {
        bookAccessService.requireAdmin(bookId, userId);
        budgetRepository.deleteAll(budgetRepository.findByBookIdAndBudgetMonth(bookId, month.atDay(1)));
        budgetMonthRepository.findById(new BudgetMonth.Key(bookId, month.atDay(1))).ifPresent(budgetMonthRepository::delete);
        budgetRepository.flush();
        budgetMonthRepository.flush();
        auditLogService.record(userId, bookId, "BUDGET_RESET", "BUDGET", null, Map.of("month", month.toString()));
        return resolveAndBuild(bookId, userId, month);
    }

    /** 이전 달 예산(그 달에 적용 중이던 예산)을 그대로 복사 (Q-03). 대상 월을 이미 직접 정했으면 409. */
    @Transactional
    public BudgetResponse copy(Long bookId, Long userId, YearMonth from, YearMonth to) {
        BookMember admin = bookAccessService.requireAdmin(bookId, userId);
        if (budgetMonthRepository.existsById(new BudgetMonth.Key(bookId, to.atDay(1)))
                || budgetRepository.existsByBookIdAndBudgetMonth(bookId, to.atDay(1))) {
            throw new BusinessException(ErrorCode.BUDGET_ALREADY_EXISTS);
        }
        List<Budget> source = sourceOf(bookId, from).map(m -> budgetRepository.findByBookIdAndBudgetMonth(bookId, m.getBudgetMonth()))
                .orElse(List.of());
        for (Budget b : source) {
            if (b.isCategoryBudget()) {
                if (!b.getCategory().isDeleted()) {
                    budgetRepository.save(Budget.of(admin.getBook(), to, b.getCategory(), b.getAmount(), userId));
                }
            } else if (b.isMemberBudget()) {
                if (isActiveMember(bookId, b.getMember().getId())) {
                    Budget copied = Budget.forMember(admin.getBook(), to, b.getMember(), userId);
                    copied.changeAmount(b.getAmount());
                    budgetRepository.save(copied);
                }
            } else {
                budgetRepository.save(Budget.of(admin.getBook(), to, null, b.getAmount(), userId));
            }
        }
        markMonth(bookId, to, userId);
        budgetRepository.flush();
        return build(bookId, userId, to, to, budgetRepository.findByBookIdAndBudgetMonth(bookId, to.atDay(1)));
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

    /** 이 달 또는 그 이전에 가장 최근 예산을 정한 달 */
    private Optional<BudgetMonth> sourceOf(Long bookId, YearMonth month) {
        return budgetMonthRepository.findFirstByBookIdAndBudgetMonthLessThanEqualOrderByBudgetMonthDesc(bookId, month.atDay(1));
    }

    private BudgetResponse resolveAndBuild(Long bookId, Long userId, YearMonth month) {
        Optional<BudgetMonth> source = sourceOf(bookId, month);
        List<Budget> budgets = source.map(m -> budgetRepository.findByBookIdAndBudgetMonth(bookId, m.getBudgetMonth()))
                .orElse(List.of());
        return build(bookId, userId, month, source.map(BudgetMonth::getMonth).orElse(null), budgets);
    }

    private void markMonth(Long bookId, YearMonth month, Long userId) {
        Instant now = clock.instant();
        budgetMonthRepository.findById(new BudgetMonth.Key(bookId, month.atDay(1))).ifPresentOrElse(
                m -> m.touch(userId, now),
                () -> budgetMonthRepository.save(BudgetMonth.of(bookId, month, userId, now)));
    }

    /**
     * 상위 예산 = 세부 예산 합계 + 여유분, 월 전체 예산 = 최상위 카테고리 예산 합계 + 여유분 (D-45).
     * 비워 둔 상위·전체는 합계로 채우고(categoryAmounts 에 상위를 더한다), 합계가 더 크면 거절한다.
     *
     * @return 저장할 월 전체 예산 (카테고리 예산이 없고 비워 두었으면 null)
     */
    private static BigDecimal linkAmounts(Map<Long, Category> categoryById, Map<Long, BigDecimal> categoryAmounts, BigDecimal total) {
        Map<Long, BigDecimal> childSums = new LinkedHashMap<>();
        for (Map.Entry<Long, BigDecimal> e : List.copyOf(categoryAmounts.entrySet())) {
            Category c = categoryById.get(e.getKey());
            if (c.isChild()) {
                childSums.merge(c.getParent().getId(), e.getValue(), BigDecimal::add);
                categoryById.putIfAbsent(c.getParent().getId(), c.getParent());
            }
        }
        childSums.forEach((parentId, sum) -> {
            BigDecimal parent = categoryAmounts.get(parentId);
            if (parent == null) {
                categoryAmounts.put(parentId, sum);
            } else if (sum.compareTo(parent) > 0) {
                throw new BusinessException(ErrorCode.INVALID_REQUEST, String.format(
                        "%s 세부 예산 합계(%,d원)가 %s 예산(%,d원)보다 커요.",
                        categoryById.get(parentId).getName(), sum.longValue(), categoryById.get(parentId).getName(), parent.longValue()));
            }
        });
        BigDecimal topSum = categoryAmounts.entrySet().stream()
                .filter(e -> !categoryById.get(e.getKey()).isChild())
                .map(Map.Entry::getValue).reduce(BigDecimal.ZERO, BigDecimal::add);
        if (total == null) {
            return categoryAmounts.isEmpty() ? null : topSum;
        }
        if (topSum.compareTo(total) > 0) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST, String.format(
                    "카테고리 예산 합계(%,d원)가 월 전체 예산(%,d원)보다 커요.", topSum.longValue(), total.longValue()));
        }
        return total;
    }

    private boolean isActiveMember(Long bookId, Long userId) {
        return bookMemberRepository.findByBookIdAndUserId(bookId, userId).filter(BookMember::isActive).isPresent();
    }

    private void upsert(Budget current, BigDecimal amount, Supplier<Budget> creator) {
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

    private BudgetResponse build(Long bookId, Long userId, YearMonth month, YearMonth sourceMonth, List<Budget> budgets) {
        List<CategorySum> spentByCategory = statisticsRepository.sumByCategory(bookId, userId, TransactionType.EXPENSE,
                month.atDay(1), month.atEndOfMonth());
        BigDecimal totalSpent = spentByCategory.stream().map(CategorySum::total).reduce(BigDecimal.ZERO, BigDecimal::add);
        // 최상위 카테고리 예산은 세부 항목 지출까지, 세부 항목 예산은 그 항목 지출만 (D-40)
        Map<Long, BigDecimal> leafSpent = spentByCategory.stream().filter(s -> s.categoryId() != null)
                .collect(Collectors.toMap(CategorySum::categoryId, CategorySum::total));
        Map<Long, List<CategorySum>> partsByTop = new LinkedHashMap<>();
        spentByCategory.stream().filter(s -> s.topId() != null)
                .forEach(s -> partsByTop.computeIfAbsent(s.topId(), k -> new ArrayList<>()).add(s));

        BudgetItem total = budgets.stream().filter(Budget::isTotalBudget).findFirst()
                .map(b -> item(b, null, null, null, null, null, null, totalSpent, List.of())).orElse(null);

        List<BudgetItem> categories = budgets.stream().filter(Budget::isCategoryBudget)
                .sorted(Comparator.<Budget>comparingInt(b -> b.getCategory().top().getSortOrder())
                        .thenComparing(b -> b.getCategory().top().getId())
                        .thenComparing(b -> b.getCategory().isChild())
                        .thenComparingInt(b -> b.getCategory().getSortOrder()))
                .map(b -> {
                    Category c = b.getCategory();
                    if (c.isChild()) {
                        return item(b, c.getId(), c.getParent().getId(), c.label(), c.displayColor(), null, null,
                                leafSpent.getOrDefault(c.getId(), BigDecimal.ZERO), List.of());
                    }
                    List<CategorySum> parts = partsByTop.getOrDefault(c.getId(), List.of());
                    BigDecimal spent = parts.stream().map(CategorySum::total).reduce(BigDecimal.ZERO, BigDecimal::add);
                    return item(b, c.getId(), null, c.label(), c.displayColor(), null, null, spent, breakdown(parts));
                })
                .toList();

        List<Budget> memberBudgets = budgets.stream().filter(Budget::isMemberBudget).toList();
        List<BudgetItem> members = List.of();
        if (!memberBudgets.isEmpty()) {
            Map<Long, BigDecimal> burden = statisticsRepository.burdenByUser(bookId, userId, month.atDay(1), month.atEndOfMonth())
                    .stream().collect(Collectors.toMap(UserSum::userId, UserSum::total));
            members = memberBudgets.stream()
                    .sorted(Comparator.comparing((Budget b) -> b.getMember().getNickname()).thenComparing(b -> b.getMember().getId()))
                    .map(b -> item(b, null, null, null, null, b.getMember().getId(), b.getMember().getNickname(),
                            burden.getOrDefault(b.getMember().getId(), BigDecimal.ZERO), List.of()))
                    .toList();
        }

        boolean inherited = sourceMonth != null && !sourceMonth.equals(month);
        return new BudgetResponse(month, sourceMonth, inherited, total, categories, members, totalSpent);
    }

    /** 세부 항목 기록이 있을 때만 세부 항목별 사용액 (금액 큰 순) */
    private static List<SpentPart> breakdown(List<CategorySum> parts) {
        if (parts.stream().noneMatch(p -> p.parentId() != null)) return List.of();
        return parts.stream()
                .sorted(Comparator.comparing(CategorySum::total).reversed())
                .map(p -> new SpentPart(p.categoryId(), p.parentId() == null ? "세부 미지정" : p.name(), p.total(), p.count()))
                .toList();
    }

    private static BudgetItem item(Budget b, Long categoryId, Long parentId, String name, String color, Long memberId,
                                   String memberName, BigDecimal spent, List<SpentPart> breakdown) {
        BigDecimal amount = b.getAmount();
        BigDecimal rate = amount.signum() == 0 ? null : spent.multiply(HUNDRED).divide(amount, 1, RoundingMode.HALF_UP);
        return new BudgetItem(b.getId(), categoryId, parentId, name, color, memberId, memberName, amount, spent, amount.subtract(spent),
                rate, spent.compareTo(amount) > 0, breakdown);
    }

    private static BigDecimal requireWonOrZero(BigDecimal amount) {
        if (Objects.requireNonNull(amount).signum() == 0) return BigDecimal.ZERO;
        return MoneyUtils.requireWon(amount);
    }
}
