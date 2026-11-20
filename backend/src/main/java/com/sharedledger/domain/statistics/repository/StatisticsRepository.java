package com.sharedledger.domain.statistics.repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;

import org.springframework.stereotype.Repository;

import com.sharedledger.domain.transaction.entity.TransactionType;

import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;

/**
 * 통계·대시보드 집계 쿼리.
 * <p>
 * <b>통계 범위 (D-03)</b>: 공유 가계부는 BOOK 거래만, 개인 가계부는 소유자(=작성자) 거래만 집계한다.
 * 공유 가계부의 PRIVATE 거래는 기본적으로 작성자 본인의 통계에도 넣지 않는다 — 공유 통계가 보는 사람마다 달라지지 않게 하기 위함.
 * 본인이 "내 나만 보기 포함"을 켠 통계(월 요약·카테고리·연간)만 {@link #SCOPE_WITH_MINE} 로 <b>요청자 본인</b>의 PRIVATE 를 더한다 (D-42).
 * 다른 구성원의 PRIVATE 는 어떤 경우에도 넣지 않는다 (핵심 정책 4). 모든 값은 JPQL 파라미터로 바인딩한다.
 */
@Repository
@RequiredArgsConstructor
public class StatisticsRepository {

    /** 통계 대상 거래 조건 (alias t) */
    private static final String SCOPE = """
            t.deletedAt is null
            and (t.visibility = com.sharedledger.domain.transaction.entity.Visibility.BOOK
                 or (t.book.type = com.sharedledger.domain.book.entity.BookType.PERSONAL and t.author.id = :userId))
            """;

    /** SCOPE + 요청자 본인의 PRIVATE (D-42, "내 나만 보기 포함"). 개인 가계부는 SCOPE 와 같다 */
    private static final String SCOPE_WITH_MINE = """
            t.deletedAt is null
            and (t.visibility = com.sharedledger.domain.transaction.entity.Visibility.BOOK or t.author.id = :userId)
            """;

    private static String scope(boolean includeMyPrivate) {
        return includeMyPrivate ? SCOPE_WITH_MINE : SCOPE;
    }

    private final EntityManager em;

    public record BookTypeSum(Long bookId, TransactionType type, BigDecimal total) {
    }

    /**
     * 카테고리(세부 항목 단위)별 합계. 세부 항목(D-40)이면 parent* 가 채워진다.
     * 최상위 기준 합계가 필요하면 {@link #topId()} 로 묶는다.
     */
    public record CategorySum(Long categoryId, String name, String color, Long parentId, String parentName,
                              String parentColor, BigDecimal total, Long count) {
        /** 통계·예산의 묶음 기준 (미분류는 null) */
        public Long topId() {
            return parentId != null ? parentId : categoryId;
        }
    }

    public record UserSum(Long userId, String nickname, BigDecimal total) {
    }

    public record BookUserSum(Long bookId, BigDecimal total) {
    }

    public record MonthSum(Integer month, TransactionType type, BigDecimal total) {
    }

    /** 가계부별 × 유형별 합계 */
    public List<BookTypeSum> sumByBookAndType(Collection<Long> bookIds, Long userId, LocalDate from, LocalDate to) {
        return sumByBookAndType(bookIds, userId, from, to, false);
    }

    /** 가계부별 × 유형별 합계 — includeMyPrivate 이면 요청자 본인의 PRIVATE 포함 (D-42) */
    public List<BookTypeSum> sumByBookAndType(Collection<Long> bookIds, Long userId, LocalDate from, LocalDate to, boolean includeMyPrivate) {
        return em.createQuery("""
                        select new com.sharedledger.domain.statistics.repository.StatisticsRepository$BookTypeSum(
                            t.book.id, t.type, sum(t.amount))
                        from Transaction t
                        where t.book.id in :bookIds and t.transactionDate between :from and :to and\s""" + scope(includeMyPrivate) + """
                        group by t.book.id, t.type
                        """, BookTypeSum.class)
                .setParameter("bookIds", bookIds).setParameter("userId", userId)
                .setParameter("from", from).setParameter("to", to)
                .getResultList();
    }

    /**
     * 공유 가계부에 내가 남긴 PRIVATE 거래의 가계부별 × 유형별 합계.
     * SCOPE(공유 통계)에서 빠진 금액을 <b>작성자 본인에게만</b> 안내하기 위한 값이다 (D-28). 통계 합계에 더하지 않는다.
     */
    public List<BookTypeSum> myPrivateByBookAndType(Collection<Long> bookIds, Long userId, LocalDate from, LocalDate to) {
        return em.createQuery("""
                        select new com.sharedledger.domain.statistics.repository.StatisticsRepository$BookTypeSum(
                            t.book.id, t.type, sum(t.amount))
                        from Transaction t
                        where t.book.id in :bookIds and t.transactionDate between :from and :to
                          and t.deletedAt is null
                          and t.book.type = com.sharedledger.domain.book.entity.BookType.SHARED
                          and t.visibility = com.sharedledger.domain.transaction.entity.Visibility.PRIVATE
                          and t.author.id = :userId
                        group by t.book.id, t.type
                        """, BookTypeSum.class)
                .setParameter("bookIds", bookIds).setParameter("userId", userId)
                .setParameter("from", from).setParameter("to", to)
                .getResultList();
    }

    /** 카테고리(세부 항목 단위)별 합계 (미분류는 categoryId null) */
    public List<CategorySum> sumByCategory(Long bookId, Long userId, TransactionType type, LocalDate from, LocalDate to) {
        return sumByCategory(bookId, userId, type, from, to, false);
    }

    /** 카테고리별 합계 — includeMyPrivate 이면 요청자 본인의 PRIVATE 포함 (D-42) */
    public List<CategorySum> sumByCategory(Long bookId, Long userId, TransactionType type, LocalDate from, LocalDate to,
                                           boolean includeMyPrivate) {
        return em.createQuery("""
                        select new com.sharedledger.domain.statistics.repository.StatisticsRepository$CategorySum(
                            c.id, c.name, c.color, p.id, p.name, p.color, sum(t.amount), count(t))
                        from Transaction t left join t.category c left join c.parent p
                        where t.book.id = :bookId and t.type = :type and t.transactionDate between :from and :to and\s""" + scope(includeMyPrivate) + """
                        group by c.id, c.name, c.color, p.id, p.name, p.color
                        order by sum(t.amount) desc
                        """, CategorySum.class)
                .setParameter("bookId", bookId).setParameter("userId", userId).setParameter("type", type)
                .setParameter("from", from).setParameter("to", to)
                .getResultList();
    }

    /** 구성원별 실제 결제 금액 (지출) */
    public List<UserSum> paidByUser(Long bookId, Long userId, LocalDate from, LocalDate to) {
        return em.createQuery("""
                        select new com.sharedledger.domain.statistics.repository.StatisticsRepository$UserSum(
                            p.id, p.nickname, sum(t.amount))
                        from Transaction t join t.payer p
                        where t.book.id = :bookId
                          and t.type = com.sharedledger.domain.transaction.entity.TransactionType.EXPENSE
                          and t.transactionDate between :from and :to and\s""" + SCOPE + """
                        group by p.id, p.nickname
                        """, UserSum.class)
                .setParameter("bookId", bookId).setParameter("userId", userId)
                .setParameter("from", from).setParameter("to", to)
                .getResultList();
    }

    /** 구성원별 최종 부담 금액 (지출의 transaction_shares) */
    public List<UserSum> burdenByUser(Long bookId, Long userId, LocalDate from, LocalDate to) {
        return em.createQuery("""
                        select new com.sharedledger.domain.statistics.repository.StatisticsRepository$UserSum(
                            u.id, u.nickname, sum(s.shareAmount))
                        from TransactionShare s join s.transaction t join s.user u
                        where t.book.id = :bookId
                          and t.type = com.sharedledger.domain.transaction.entity.TransactionType.EXPENSE
                          and t.transactionDate between :from and :to and\s""" + SCOPE + """
                        group by u.id, u.nickname
                        """, UserSum.class)
                .setParameter("bookId", bookId).setParameter("userId", userId)
                .setParameter("from", from).setParameter("to", to)
                .getResultList();
    }

    /** 여러 가계부에서 내 부담액 합계 (대시보드 공유 가계부 카드) */
    public List<BookUserSum> myBurdenByBook(Collection<Long> bookIds, Long userId, LocalDate from, LocalDate to) {
        return em.createQuery("""
                        select new com.sharedledger.domain.statistics.repository.StatisticsRepository$BookUserSum(
                            t.book.id, sum(s.shareAmount))
                        from TransactionShare s join s.transaction t
                        where t.book.id in :bookIds and s.user.id = :userId
                          and t.type = com.sharedledger.domain.transaction.entity.TransactionType.EXPENSE
                          and t.transactionDate between :from and :to and\s""" + SCOPE + """
                        group by t.book.id
                        """, BookUserSum.class)
                .setParameter("bookIds", bookIds).setParameter("userId", userId)
                .setParameter("from", from).setParameter("to", to)
                .getResultList();
    }

    /** 연간 월별 합계 */
    public List<MonthSum> sumByMonth(Long bookId, Long userId, int year) {
        return sumByMonth(bookId, userId, year, false);
    }

    /** 연간 월별 합계 — includeMyPrivate 이면 요청자 본인의 PRIVATE 포함 (D-42) */
    public List<MonthSum> sumByMonth(Long bookId, Long userId, int year, boolean includeMyPrivate) {
        return em.createQuery("""
                        select new com.sharedledger.domain.statistics.repository.StatisticsRepository$MonthSum(
                            cast(extract(month from t.transactionDate) as Integer), t.type, sum(t.amount))
                        from Transaction t
                        where t.book.id = :bookId and t.transactionDate between :from and :to and\s""" + scope(includeMyPrivate) + """
                        group by extract(month from t.transactionDate), t.type
                        """, MonthSum.class)
                .setParameter("bookId", bookId).setParameter("userId", userId)
                .setParameter("from", LocalDate.of(year, 1, 1)).setParameter("to", LocalDate.of(year, 12, 31))
                .getResultList();
    }
}
