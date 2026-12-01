package com.sharedledger.domain.transaction.repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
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

    /** 주어진 거래 중 지금 요청자가 볼 수 있는 것의 id (정산 스냅샷에서 볼 수 없게 된 거래를 가릴 때) */
    @Query("""
            select t.id from Transaction t
            where t.id in :ids and t.book.id = :bookId and t.deletedAt is null
              and (t.visibility = com.sharedledger.domain.transaction.entity.Visibility.BOOK or t.author.id = :userId)
            """)
    List<Long> findVisibleIds(@Param("bookId") Long bookId, @Param("ids") Collection<Long> ids, @Param("userId") Long userId);

    /**
     * 공개 범위 일괄 변경용 (D-46): 요청자가 볼 수 있는 거래를 id 순으로 행 잠금한다.
     * 같은 순서로 잠가 동시 요청끼리 교착되지 않게 하고, 정산 생성({@link #findSettleableForUpdate})과도 직렬화된다.
     */
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select t from Transaction t
            where t.id in :ids and t.book.id = :bookId and t.deletedAt is null
              and (t.visibility = com.sharedledger.domain.transaction.entity.Visibility.BOOK or t.author.id = :userId)
            order by t.id
            """)
    List<Transaction> findVisibleForUpdate(@Param("bookId") Long bookId, @Param("ids") Collection<Long> ids,
                                           @Param("userId") Long userId);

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

    /** 정산 취소 시 잠금 해제 */
    @org.springframework.data.jpa.repository.Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update Transaction t set t.settlementId = null where t.settlementId = :settlementId")
    int unlockBySettlement(@Param("settlementId") Long settlementId);

    // ------------------------------------------------------------------ 카테고리 관리 (D-40)

    interface CategoryUsageRow {
        Long getCategoryId();

        Long getCount();
    }

    /**
     * 카테고리별 거래 수 (기간 무관). 요청자가 볼 수 있는 거래만 센다 —
     * 남의 PRIVATE 거래로 "쓰는 중"이 드러나지 않게 한다.
     */
    @Query("""
            select t.category.id as categoryId, count(t) as count from Transaction t
            where t.book.id = :bookId and t.deletedAt is null and t.category is not null
              and (t.visibility = com.sharedledger.domain.transaction.entity.Visibility.BOOK or t.author.id = :userId)
            group by t.category.id
            """)
    List<CategoryUsageRow> countVisibleByCategory(@Param("bookId") Long bookId, @Param("userId") Long userId);

    // ------------------------------------------------------------------ 가져오기 (D-35, D-36)

    /** 중복 판단용: 기간 안에서 요청자가 볼 수 있는 거래의 비교 값만 (남의 PRIVATE 거래는 제외) */
    interface ImportCompareRow {
        LocalDate getDate();

        BigDecimal getAmount();

        com.sharedledger.domain.transaction.entity.TransactionType getType();

        String getTitle();

        Long getAuthorId();

        String getFingerprint();
    }

    @Query("""
            select t.transactionDate as date, t.amount as amount, t.type as type, t.title as title,
                   t.author.id as authorId, t.importFingerprint as fingerprint
            from Transaction t
            where t.book.id = :bookId and t.deletedAt is null
              and t.transactionDate between :from and :to
              and (t.visibility = com.sharedledger.domain.transaction.entity.Visibility.BOOK or t.author.id = :userId)
            order by t.transactionDate, t.id
            """)
    List<ImportCompareRow> findVisibleForImportCompare(@Param("bookId") Long bookId, @Param("userId") Long userId,
                                                       @Param("from") LocalDate from, @Param("to") LocalDate to);

    /** 내가 이 가계부에 이미 가져온(삭제되지 않은) 행 지문 */
    @Query("""
            select t.importFingerprint from Transaction t
            where t.book.id = :bookId and t.author.id = :userId and t.deletedAt is null
              and t.importFingerprint in :fingerprints
            """)
    List<String> findMyImportFingerprints(@Param("bookId") Long bookId, @Param("userId") Long userId,
                                          @Param("fingerprints") java.util.Collection<String> fingerprints);

    /** 되돌리기: 묶음의 남은 거래를 잠근다 (같은 때 정산에 들어가지 않게) */
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from Transaction t where t.importBatchId = :batchId and t.deletedAt is null order by t.id")
    List<Transaction> findAliveByImportBatchForUpdate(@Param("batchId") Long batchId);

    interface BatchCountRow {
        Long getBatchId();

        long getRemaining();

        long getLocked();
    }

    /** 묶음별 남은 거래 수·정산에 묶인 수 (가져온 사람 본인 화면용) */
    @Query("""
            select t.importBatchId as batchId, count(t) as remaining,
                   sum(case when t.settlementId is not null then 1 else 0 end) as locked
            from Transaction t
            where t.importBatchId in :batchIds and t.deletedAt is null
            group by t.importBatchId
            """)
    List<BatchCountRow> countAliveByImportBatch(@Param("batchIds") java.util.Collection<Long> batchIds);

    interface DailySumRow {
        LocalDate getDate();

        BigDecimal getIncome();

        BigDecimal getExpense();
    }

    /**
     * 일자별 수입·지출 합계 (요청자가 볼 수 있는 거래 기준).
     * {@code includeMine=false} 면 공유 거래(BOOK)만 — 공유 가계부 달력의 "내 나만 보기 포함" 끔 (D-42 보완).
     * 다른 구성원의 PRIVATE 는 어느 쪽이든 들어가지 않는다.
     */
    @Query("""
            select t.transactionDate as date,
                   sum(case when t.type = com.sharedledger.domain.transaction.entity.TransactionType.INCOME then t.amount end) as income,
                   sum(case when t.type = com.sharedledger.domain.transaction.entity.TransactionType.EXPENSE then t.amount end) as expense
            from Transaction t
            where t.book.id = :bookId and t.deletedAt is null
              and t.transactionDate between :from and :to
              and (t.visibility = com.sharedledger.domain.transaction.entity.Visibility.BOOK
                   or (:includeMine = true and t.author.id = :userId))
            group by t.transactionDate
            order by t.transactionDate
            """)
    List<DailySumRow> dailySums(@Param("bookId") Long bookId, @Param("userId") Long userId,
                                @Param("from") LocalDate from, @Param("to") LocalDate to,
                                @Param("includeMine") boolean includeMine);

    /**
     * 내가 마지막으로 거래를 기록한 가계부 (지금도 활성 구성원인, 삭제되지 않은 가계부만, 등록 시각 최신순).
     * 로그인했을 때 처음 열 가계부 (D-43). 내가 쓴 거래만 보므로 남의 거래·PRIVATE 와 무관하다.
     */
    @Query("""
            select t.book.id from Transaction t
            where t.author.id = :userId and t.deletedAt is null and t.book.deletedAt is null
              and exists (select m.id from BookMember m
                          where m.book = t.book and m.user.id = :userId
                            and m.status = com.sharedledger.domain.book.entity.MemberStatus.ACTIVE)
            order by t.createdAt desc, t.id desc
            """)
    List<Long> findRecentBookIds(@Param("userId") Long userId, Pageable pageable);
}
