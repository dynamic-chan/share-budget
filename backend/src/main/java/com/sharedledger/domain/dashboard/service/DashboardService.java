package com.sharedledger.domain.dashboard.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.sharedledger.domain.book.entity.Book;
import com.sharedledger.domain.book.entity.BookMember;
import com.sharedledger.domain.book.entity.BookType;
import com.sharedledger.domain.book.repository.BookMemberRepository;
import com.sharedledger.domain.dashboard.dto.DashboardResponse;
import com.sharedledger.domain.dashboard.dto.DashboardResponse.PersonalArea;
import com.sharedledger.domain.dashboard.dto.DashboardResponse.RecentTransaction;
import com.sharedledger.domain.dashboard.dto.DashboardResponse.SharedBookCard;
import com.sharedledger.domain.statistics.dto.StatisticsDtos.CategoryStat;
import com.sharedledger.domain.statistics.repository.StatisticsRepository;
import com.sharedledger.domain.statistics.repository.StatisticsRepository.BookTypeSum;
import com.sharedledger.domain.statistics.service.StatisticsService;
import com.sharedledger.domain.transaction.entity.Transaction;
import com.sharedledger.domain.transaction.entity.TransactionType;
import com.sharedledger.domain.transaction.entity.Visibility;
import com.sharedledger.domain.transaction.repository.TransactionRepository;
import com.sharedledger.global.util.AppTime;

import lombok.RequiredArgsConstructor;

/** 통합 대시보드 (F12). 개인·공유를 분리 집계하고 합산 잔액은 만들지 않는다 (D-18). */
@Service
@RequiredArgsConstructor
public class DashboardService {

    private static final int TOP_CATEGORIES = 5;
    private static final int RECENT = 10;

    private final BookMemberRepository bookMemberRepository;
    private final StatisticsRepository statisticsRepository;
    private final StatisticsService statisticsService;
    private final TransactionRepository transactionRepository;
    private final Clock clock;

    /**
     * @param recentType 최근 거래를 이 유형의 가계부로만 좁힌다(null = 전체). 홈은 지금 열린 가계부 유형만 보여 준다 (D-44)
     */
    @Transactional(readOnly = true)
    public DashboardResponse get(Long userId, YearMonth month, BookType recentType) {
        YearMonth target = month == null ? AppTime.thisMonth(clock) : month;
        LocalDate from = target.atDay(1);
        LocalDate to = target.atEndOfMonth();

        List<Book> books = bookMemberRepository.findActiveWithBookByUserId(userId).stream().map(BookMember::getBook).toList();
        if (books.isEmpty()) {
            return new DashboardResponse(target, null, List.of(), List.of());
        }
        List<Long> bookIds = books.stream().map(Book::getId).toList();

        Map<Long, List<BookTypeSum>> sums = statisticsRepository.sumByBookAndType(bookIds, userId, from, to).stream()
                .collect(Collectors.groupingBy(BookTypeSum::bookId));
        Map<Long, List<BookTypeSum>> myPrivate = statisticsRepository.myPrivateByBookAndType(bookIds, userId, from, to).stream()
                .collect(Collectors.groupingBy(BookTypeSum::bookId));
        Map<Long, BigDecimal> myBurden = statisticsRepository.myBurdenByBook(bookIds, userId, from, to).stream()
                .collect(Collectors.toMap(StatisticsRepository.BookUserSum::bookId, StatisticsRepository.BookUserSum::total));
        Map<Long, Long> memberCounts = bookMemberRepository.countActiveByBookIds(bookIds).stream()
                .collect(Collectors.toMap(BookMemberRepository.ActiveMemberCount::getBookId,
                        BookMemberRepository.ActiveMemberCount::getCount));

        PersonalArea personal = books.stream().filter(Book::isPersonal).findFirst()
                .map(b -> personalArea(b, sums, userId, target))
                .orElse(null);
        List<SharedBookCard> shared = books.stream().filter(Book::isShared)
                .map(b -> sharedCard(b, sums, myPrivate, myBurden, memberCounts, userId, from, to))
                .toList();

        List<Long> recentBookIds = recentType == null ? bookIds
                : books.stream().filter(b -> b.getType() == recentType).map(Book::getId).toList();
        return new DashboardResponse(target, personal, shared, recent(recentBookIds, userId));
    }

    private PersonalArea personalArea(Book book, Map<Long, List<BookTypeSum>> sums, Long userId, YearMonth month) {
        List<BookTypeSum> s = sums.getOrDefault(book.getId(), List.of());
        BigDecimal income = sum(s, TransactionType.INCOME);
        BigDecimal expense = sum(s, TransactionType.EXPENSE);
        List<CategoryStat> top = statisticsService.categories(book.getId(), userId, month, TransactionType.EXPENSE)
                .categories().stream().limit(TOP_CATEGORIES).toList();
        return new PersonalArea(book.getId(), book.getName(), income, expense, income.subtract(expense), top);
    }

    private SharedBookCard sharedCard(Book book, Map<Long, List<BookTypeSum>> sums, Map<Long, List<BookTypeSum>> myPrivate,
                                      Map<Long, BigDecimal> myBurden,
                                      Map<Long, Long> memberCounts, Long userId, LocalDate from, LocalDate to) {
        List<BookTypeSum> s = sums.getOrDefault(book.getId(), List.of());
        BigDecimal income = sum(s, TransactionType.INCOME);
        BigDecimal expense = sum(s, TransactionType.EXPENSE);
        List<BookTypeSum> mine = myPrivate.getOrDefault(book.getId(), List.of());
        BigDecimal myPaid = statisticsRepository.paidByUser(book.getId(), userId, from, to).stream()
                .filter(u -> u.userId().equals(userId)).map(StatisticsRepository.UserSum::total)
                .findFirst().orElse(BigDecimal.ZERO);
        return new SharedBookCard(book.getId(), book.getName(), book.getColor(), memberCounts.getOrDefault(book.getId(), 0L),
                income, expense, income.subtract(expense), myPaid, myBurden.getOrDefault(book.getId(), BigDecimal.ZERO),
                sum(mine, TransactionType.INCOME), sum(mine, TransactionType.EXPENSE));
    }

    /** 내가 볼 수 있는 거래(공유 + 내 PRIVATE) 중 최근 등록순 */
    private List<RecentTransaction> recent(List<Long> bookIds, Long userId) {
        if (bookIds.isEmpty()) {
            return List.of();
        }
        Specification<Transaction> visible = (root, query, cb) -> cb.and(
                root.get("book").get("id").in(bookIds),
                cb.isNull(root.get("deletedAt")),
                cb.or(cb.equal(root.get("visibility"), Visibility.BOOK), cb.equal(root.get("author").get("id"), userId)));
        PageRequest page = PageRequest.of(0, RECENT, Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id")));
        return transactionRepository.findAll(visible, page).stream()
                .map(t -> new RecentTransaction(t.getId(), t.getBook().getId(), t.getBook().getName(), t.getType(),
                        t.getVisibility(), t.getTitle(), t.getAmount(), t.getTransactionDate(),
                        t.getCategory() == null ? null : t.getCategory().label()))
                .toList();
    }

    private static BigDecimal sum(List<BookTypeSum> sums, TransactionType type) {
        return sums.stream().filter(x -> x.type() == type).map(BookTypeSum::total).reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
