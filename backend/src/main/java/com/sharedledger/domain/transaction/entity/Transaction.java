package com.sharedledger.domain.transaction.entity;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import com.sharedledger.domain.book.entity.Book;
import com.sharedledger.domain.category.entity.Category;
import com.sharedledger.domain.paymentmethod.entity.PaymentMethod;
import com.sharedledger.domain.user.entity.User;
import com.sharedledger.global.entity.SoftDeletableEntity;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 거래. 유형(type)과 공개 범위(visibility)를 따로 가진다 (D-01).
 * <p>
 * 불변식(서비스 + DB CHECK 로 보장): 지출만 부담 방식·부담 내역을 가진다, PRIVATE 의 결제자는 작성자,
 * 부담액 합계 = 금액, 정산에 포함되면({@link #isLocked()}) 수정·삭제 불가 (D-05).
 */
@Getter
@Entity
@Table(name = "transactions")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Transaction extends SoftDeletableEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "book_id", nullable = false)
    private Book book;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TransactionType type;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Visibility visibility;

    @Column(nullable = false, length = 100)
    private String title;

    @Column(nullable = false, precision = 15, scale = 2)
    private BigDecimal amount;

    @Column(name = "transaction_date", nullable = false)
    private LocalDate transactionDate;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "category_id")
    private Category category;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "payment_method_id")
    private PaymentMethod paymentMethod;

    /** 실제 결제자 (수입은 수령자). 작성자와 다를 수 있다. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "payer_id", nullable = false)
    private User payer;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "author_id", nullable = false)
    private User author;

    @Enumerated(EnumType.STRING)
    @Column(name = "share_type", length = 20)
    private ShareType shareType;

    @Column(length = 500)
    private String memo;

    /** REQUESTED/COMPLETED 정산에 포함되면 해당 정산 id (수정·삭제 잠금) */
    @Column(name = "settlement_id")
    private Long settlementId;

    @Column(name = "recurring_transaction_id")
    private Long recurringTransactionId;

    /** 명세서·문자에서 가져온 거래의 묶음 (직접 입력은 null, D-35) */
    @Column(name = "import_batch_id")
    private Long importBatchId;

    /** 가져온 행 지문 — 같은 행을 두 번 넣지 않기 위함 (D-36) */
    @Column(name = "import_fingerprint", length = 64)
    private String importFingerprint;

    @Version
    @Column(nullable = false)
    private Long version;

    @OneToMany(mappedBy = "transaction", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<TransactionShare> shares = new ArrayList<>();

    @SuppressWarnings("java:S107") // 거래 정보 자체가 많은 필드를 가진다
    public static Transaction create(Book book, TransactionType type, Visibility visibility, String title,
                                     BigDecimal amount, LocalDate transactionDate, Category category,
                                     PaymentMethod paymentMethod, User payer, User author,
                                     ShareType shareType, String memo) {
        Transaction tx = new Transaction();
        tx.book = book;
        tx.author = author;
        tx.apply(type, visibility, title, amount, transactionDate, category, paymentMethod, payer, shareType, memo);
        return tx;
    }

    @SuppressWarnings("java:S107")
    public void update(TransactionType type, Visibility visibility, String title, BigDecimal amount,
                       LocalDate transactionDate, Category category, PaymentMethod paymentMethod,
                       User payer, ShareType shareType, String memo) {
        apply(type, visibility, title, amount, transactionDate, category, paymentMethod, payer, shareType, memo);
    }

    private void apply(TransactionType type, Visibility visibility, String title, BigDecimal amount,
                       LocalDate transactionDate, Category category, PaymentMethod paymentMethod,
                       User payer, ShareType shareType, String memo) {
        this.type = type;
        this.visibility = visibility;
        this.title = title;
        this.amount = amount;
        this.transactionDate = transactionDate;
        this.category = category;
        this.paymentMethod = paymentMethod;
        this.payer = payer;
        this.shareType = type == TransactionType.EXPENSE ? shareType : null;
        this.memo = memo;
    }

    /**
     * 공개 범위만 바꾼다 (D-46 일괄 변경). 결제자·부담 방식도 그 공개 범위의 기본값으로 함께 바꾸고,
     * 부담 내역은 호출자가 {@link #clearShares()} → flush → {@link #addShare} 로 다시 채운다.
     */
    public void changeVisibility(Visibility visibility, User payer, ShareType shareType) {
        this.visibility = visibility;
        this.payer = payer;
        this.shareType = type == TransactionType.EXPENSE ? shareType : null;
    }

    public List<TransactionShare> getShares() {
        return Collections.unmodifiableList(shares);
    }

    public void addShare(User user, BigDecimal ratio, BigDecimal shareAmount) {
        shares.add(TransactionShare.of(this, user, ratio, shareAmount));
    }

    /**
     * 부담 내역을 비운다. 같은 사용자를 다시 추가할 경우 Hibernate 가 INSERT 를 DELETE 보다 먼저 실행하므로
     * (uk_tx_shares_tx_user 충돌) 호출 후 flush 한 다음 {@link #addShare} 해야 한다.
     */
    public void clearShares() {
        shares.clear();
    }

    /** 가져오기로 등록한 거래 표시 (등록 직후, 저장 전에만) */
    public void markImported(Long batchId, String fingerprint) {
        this.importBatchId = batchId;
        this.importFingerprint = fingerprint;
    }

    public boolean isImported() {
        return importBatchId != null;
    }

    public boolean isPrivate() {
        return visibility == Visibility.PRIVATE;
    }

    public boolean isLocked() {
        return settlementId != null;
    }

    public void lockBy(Long settlementId) {
        this.settlementId = settlementId;
    }

    public void unlock() {
        this.settlementId = null;
    }

    /** 요청자가 이 거래를 볼 수 있는지 (가계부 구성원 여부는 호출 전에 별도 검증) */
    public boolean isVisibleTo(Long userId) {
        return visibility == Visibility.BOOK || author.getId().equals(userId);
    }
}
