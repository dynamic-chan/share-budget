package com.sharedledger.domain.statistics.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.sharedledger.domain.book.service.BookAccessService;
import com.sharedledger.domain.statistics.dto.StatisticsDtos.CategoryResponse;
import com.sharedledger.domain.statistics.dto.StatisticsDtos.CategoryStat;
import com.sharedledger.domain.statistics.dto.StatisticsDtos.MemberResponse;
import com.sharedledger.domain.statistics.dto.StatisticsDtos.MemberStat;
import com.sharedledger.domain.statistics.dto.StatisticsDtos.MonthPoint;
import com.sharedledger.domain.statistics.dto.StatisticsDtos.MonthlyResponse;
import com.sharedledger.domain.statistics.dto.StatisticsDtos.Totals;
import com.sharedledger.domain.statistics.dto.StatisticsDtos.YearlyResponse;
import com.sharedledger.domain.statistics.repository.StatisticsRepository;
import com.sharedledger.domain.statistics.repository.StatisticsRepository.BookTypeSum;
import com.sharedledger.domain.statistics.repository.StatisticsRepository.CategorySum;
import com.sharedledger.domain.statistics.repository.StatisticsRepository.UserSum;
import com.sharedledger.domain.transaction.entity.TransactionType;
import com.sharedledger.global.util.AppTime;

import lombok.RequiredArgsConstructor;

/**
 * 통계 (F06). 범위는 {@link StatisticsRepository} 참고 (공유 = BOOK 거래만, D-03).
 * includeMyPrivate = 요청자 본인의 나만 보기 거래 포함 (D-42, 월 요약·카테고리·연간만. 구성원별은 항상 BOOK 만).
 */
@Service
@RequiredArgsConstructor
public class StatisticsService {

    private static final BigDecimal HUNDRED = new BigDecimal("100");

    private final StatisticsRepository statisticsRepository;
    private final BookAccessService bookAccessService;
    private final Clock clock;

    @Transactional(readOnly = true)
    public MonthlyResponse monthly(Long bookId, Long userId, YearMonth month, boolean includeMyPrivate) {
        bookAccessService.requireMember(bookId, userId);
        YearMonth target = month == null ? AppTime.thisMonth(clock) : month;
        Totals current = totals(bookId, userId, target, includeMyPrivate);
        Totals previous = totals(bookId, userId, target.minusMonths(1), includeMyPrivate);
        return new MonthlyResponse(target, current, previous,
                current.income().subtract(previous.income()), current.expense().subtract(previous.expense()),
                rate(current.income(), previous.income()), rate(current.expense(), previous.expense()));
    }

    @Transactional(readOnly = true)
    public CategoryResponse categories(Long bookId, Long userId, YearMonth month, TransactionType type) {
        return categories(bookId, userId, month, type, false);
    }

    @Transactional(readOnly = true)
    public CategoryResponse categories(Long bookId, Long userId, YearMonth month, TransactionType type, boolean includeMyPrivate) {
        bookAccessService.requireMember(bookId, userId);
        YearMonth target = month == null ? AppTime.thisMonth(clock) : month;
        TransactionType t = type == null ? TransactionType.EXPENSE : type;
        var sums = statisticsRepository.sumByCategory(bookId, userId, t, target.atDay(1), target.atEndOfMonth(), includeMyPrivate);
        BigDecimal total = sums.stream().map(CategorySum::total).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new CategoryResponse(target, t, total, rollUp(sums, total));
    }

    /** 세부 항목 합계를 최상위 카테고리로 묶는다 (금액 큰 순). 미분류(null)는 하나로 */
    static List<CategoryStat> rollUp(List<CategorySum> sums, BigDecimal total) {
        Map<Long, List<CategorySum>> byTop = new LinkedHashMap<>();
        for (CategorySum s : sums) byTop.computeIfAbsent(s.topId(), k -> new ArrayList<>()).add(s);
        List<CategoryStat> result = new ArrayList<>();
        byTop.forEach((topId, parts) -> {
            BigDecimal amount = parts.stream().map(CategorySum::total).reduce(BigDecimal.ZERO, BigDecimal::add);
            long count = parts.stream().mapToLong(CategorySum::count).sum();
            CategorySum first = parts.get(0);
            String name = topId == null ? "미분류" : first.parentId() != null ? first.parentName() : first.name();
            String color = first.parentId() != null ? first.parentColor() : first.color();
            List<CategoryStat> children = parts.stream().noneMatch(p -> p.parentId() != null) ? List.of()
                    : parts.stream()
                            .sorted(Comparator.comparing(CategorySum::total).reversed())
                            .map(p -> new CategoryStat(p.categoryId(), p.parentId() == null ? "세부 미지정" : p.name(), color,
                                    p.total(), share(p.total(), amount), p.count(), List.of()))
                            .toList();
            result.add(new CategoryStat(topId, name, color, amount, share(amount, total), count, children));
        });
        result.sort(Comparator.comparing(CategoryStat::amount).reversed());
        return result;
    }

    /** 구성원별 결제액·부담액 (공유 가계부 BOOK 지출 기준). 현재 활동 여부와 관계없이 그 달 기록이 있는 사람 모두 */
    @Transactional(readOnly = true)
    public MemberResponse members(Long bookId, Long userId, YearMonth month) {
        bookAccessService.requireMember(bookId, userId);
        YearMonth target = month == null ? AppTime.thisMonth(clock) : month;
        var from = target.atDay(1);
        var to = target.atEndOfMonth();

        Map<Long, MemberStat> stats = new LinkedHashMap<>();
        for (UserSum paid : statisticsRepository.paidByUser(bookId, userId, from, to)) {
            stats.put(paid.userId(), new MemberStat(paid.userId(), paid.nickname(), paid.total(), BigDecimal.ZERO, paid.total()));
        }
        for (UserSum burden : statisticsRepository.burdenByUser(bookId, userId, from, to)) {
            MemberStat prev = stats.get(burden.userId());
            BigDecimal paid = prev == null ? BigDecimal.ZERO : prev.paid();
            stats.put(burden.userId(), new MemberStat(burden.userId(), burden.nickname(), paid, burden.total(),
                    paid.subtract(burden.total())));
        }
        List<MemberStat> sorted = new ArrayList<>(stats.values());
        sorted.sort(Comparator.comparing(MemberStat::burden).reversed());
        return new MemberResponse(target, sorted);
    }

    @Transactional(readOnly = true)
    public YearlyResponse yearly(Long bookId, Long userId, Integer year, boolean includeMyPrivate) {
        bookAccessService.requireMember(bookId, userId);
        int y = year == null ? AppTime.today(clock).getYear() : year;
        var sums = statisticsRepository.sumByMonth(bookId, userId, y, includeMyPrivate);
        List<MonthPoint> months = IntStream.rangeClosed(1, 12)
                .mapToObj(m -> new MonthPoint(m, pick(sums, m, TransactionType.INCOME), pick(sums, m, TransactionType.EXPENSE)))
                .toList();
        BigDecimal income = months.stream().map(MonthPoint::income).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal expense = months.stream().map(MonthPoint::expense).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new YearlyResponse(y, months, Totals.of(income, expense));
    }

    /** 가계부 1개의 월 합계 */
    private Totals totals(Long bookId, Long userId, YearMonth month, boolean includeMyPrivate) {
        List<BookTypeSum> sums = statisticsRepository.sumByBookAndType(List.of(bookId), userId, month.atDay(1), month.atEndOfMonth(),
                includeMyPrivate);
        return Totals.of(sumOf(sums, TransactionType.INCOME), sumOf(sums, TransactionType.EXPENSE));
    }

    static BigDecimal sumOf(List<BookTypeSum> sums, TransactionType type) {
        return sums.stream().filter(s -> s.type() == type).map(BookTypeSum::total).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /** 증감률(%) = (현재 − 이전) / 이전 × 100, 이전이 0 이면 계산 불가(null) */
    static BigDecimal rate(BigDecimal current, BigDecimal previous) {
        if (previous.signum() == 0) return null;
        return current.subtract(previous).multiply(HUNDRED).divide(previous, 1, RoundingMode.HALF_UP);
    }

    private static BigDecimal share(BigDecimal part, BigDecimal total) {
        return total.signum() == 0 ? BigDecimal.ZERO : part.multiply(HUNDRED).divide(total, 1, RoundingMode.HALF_UP);
    }

    private static BigDecimal pick(List<StatisticsRepository.MonthSum> sums, int month, TransactionType type) {
        return sums.stream().filter(s -> s.month() == month && s.type() == type)
                .map(StatisticsRepository.MonthSum::total).findFirst().orElse(BigDecimal.ZERO);
    }
}
