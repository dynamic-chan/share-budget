package com.sharedledger.domain.transaction.repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.sharedledger.domain.transaction.entity.Transaction;

/**
 * 거래 조회는 항상 가시성 조건 (visibility = BOOK OR author = :userId) 과 deleted_at IS NULL 을 포함한다.
 * 목록은 {@link TransactionSpecs#visibleIn} 을, 집계는 아래 쿼리를 사용한다.
 */
public interface TransactionRepository extends JpaRepository<Transaction, Long>, JpaSpecificationExecutor<Transaction> {

    /** 목록용: 화면에 필요한 연관 엔티티를 함께 가져와 N+1 을 막는다 (부담 내역은 상세에서만) */
    @Override
    @EntityGraph(attributePaths = {"book", "category", "paymentMethod", "payer", "author"})
    Page<Transaction> findAll(Specification<Transaction> spec, Pageable pageable);

    /** 상세용: 요청자가 볼 수 있는 거래만 */
    @Query("""
            select t from Transaction t
            where t.id = :id and t.book.id = :bookId and t.deletedAt is null
              and (t.visibility = com.sharedledger.domain.transaction.entity.Visibility.BOOK or t.author.id = :userId)
            """)
    Optional<Transaction> findVisible(@Param("bookId") Long bookId, @Param("id") Long id, @Param("userId") Long userId);

    /**
     * 정산 대상 거래를 잠근다: 기간 내 미정산 BOOK 지출 (D-03, D-19).
     * FOR UPDATE 로 잠가 동시에 만든 두 정산에 같은 거래가 들어가지 않게 한다.
     * PostgreSQL 은 FOR UPDATE 와 DISTINCT·외부 조인을 함께 쓸 수 없으므로 조인 없이 조회하고,
     * 부담 내역 등은 hibernate.default_batch_fetch_size 로 묶어서 읽는다.
     */
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select t from Transaction t
            where t.book.id = :bookId and t.deletedAt is null and t.settlementId is null
              and t.type = com.sharedledger.domain.transaction.entity.TransactionType.EXPENSE
              and t.visibility = com.sharedledger.domain.transaction.entity.Visibility.BOOK
              and t.transactionDate between :from and :to
            order by t.transactionDate, t.id
            """)
    List<Transaction> findSettleableForUpdate(@Param("bookId") Long bookId, @Param("from") LocalDate from,
                                              @Param("to") LocalDate to);

    /** 미리보기용 (잠금 없음) */
    @Query("""
            select distinct t from Transaction t
            left join fetch t.shares s left join fetch s.user
            join fetch t.payer
            where t.book.id = :bookId and t.deletedAt is null and t.settlementId is null
              and t.type = com.sharedledger.domain.transaction.entity.TransactionType.EXPENSE
              and t.visibility = com.sharedledger.domain.transaction.entity.Visibility.BOOK
              and t.transactionDate between :from and :to
            """)
    List<Transaction> findSettleable(@Param("bookId") Long bookId, @Param("from") LocalDate from,
                                     @Param("to") LocalDate to);

    /** 공유 가계부에 남은 내 PRIVATE 거래를 잠가서 가져온다 — 개인 가계부로 옮기기 (D-34). transactionId 가 null 이면 전부 */
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select t from Transaction t
            where t.book.id = :bookId and t.author.id = :userId and t.deletedAt is null
              and t.visibility = com.sharedledger.domain.transaction.entity.Visibility.PRIVATE
              and (:transactionId is null or t.id = :transactionId)
            order by t.transactionDate, t.id
            """)
    List<Transaction> findMyPrivateForUpdate(@Param("bookId") Long bookId, @Param("userId") Long userId,
                                             @Param("transactionId") Long transactionId);

    /** 공유 가계부에 남은 내 PRIVATE 거래 건수 (정리 안내용, D-34) */
    @Query("""
            select count(t) from Transaction t
            where t.book.id = :bookId and t.author.id = :userId and t.deletedAt is null
              and t.visibility = com.sharedledger.domain.transaction.entity.Visibility.PRIVATE
            """)
    long countMyPrivate(@Param("bookId") Long bookId, @Param("userId") Long userId);

    /** 정산 취소 시 잠금 해제 */
    @org.springframework.data.jpa.repository.Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update Transaction t set t.settlementId = null where t.settlementId = :settlementId")
    int unlockBySettlement(@Param("settlementId") Long settlementId);

    interface DailySumRow {
        LocalDate getDate();

        BigDecimal getIncome();

        BigDecimal getExpense();
    }

    /** 일자별 수입·지출 합계 (요청자가 볼 수 있는 거래 기준) */
    @Query("""
            select t.transactionDate as date,
                   sum(case when t.type = com.sharedledger.domain.transaction.entity.TransactionType.INCOME then t.amount end) as income,
                   sum(case when t.type = com.sharedledger.domain.transaction.entity.TransactionType.EXPENSE then t.amount end) as expense
            from Transaction t
            where t.book.id = :bookId and t.deletedAt is null
              and t.transactionDate between :from and :to
              and (t.visibility = com.sharedledger.domain.transaction.entity.Visibility.BOOK or t.author.id = :userId)
            group by t.transactionDate
            order by t.transactionDate
            """)
    List<DailySumRow> dailySums(@Param("bookId") Long bookId, @Param("userId") Long userId,
                                @Param("from") LocalDate from, @Param("to") LocalDate to);
}
