package com.sharedledger.db;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import com.sharedledger.domain.audit.entity.AuditLog;
import com.sharedledger.domain.audit.repository.AuditLogRepository;
import com.sharedledger.domain.auth.entity.RefreshToken;
import com.sharedledger.domain.auth.repository.RefreshTokenRepository;
import com.sharedledger.domain.book.entity.Book;
import com.sharedledger.domain.book.entity.BookMember;
import com.sharedledger.domain.book.entity.BookType;
import com.sharedledger.domain.book.entity.MemberStatus;
import com.sharedledger.domain.book.repository.BookMemberRepository;
import com.sharedledger.domain.book.repository.BookRepository;
import com.sharedledger.domain.budget.entity.Budget;
import com.sharedledger.domain.budget.repository.BudgetRepository;
import com.sharedledger.domain.category.entity.Category;
import com.sharedledger.domain.category.repository.CategoryRepository;
import com.sharedledger.domain.invitation.entity.BookInvitation;
import com.sharedledger.domain.invitation.repository.BookInvitationRepository;
import com.sharedledger.domain.paymentmethod.repository.PaymentMethodRepository;
import com.sharedledger.domain.settlement.entity.Settlement;
import com.sharedledger.domain.settlement.entity.SettlementTransaction;
import com.sharedledger.domain.settlement.repository.SettlementRepository;
import com.sharedledger.domain.transaction.entity.ShareType;
import com.sharedledger.domain.transaction.entity.Transaction;
import com.sharedledger.domain.transaction.entity.TransactionShare;
import com.sharedledger.domain.transaction.entity.TransactionType;
import com.sharedledger.domain.transaction.entity.Visibility;
import com.sharedledger.domain.transaction.repository.TransactionRepository;
import com.sharedledger.domain.user.entity.Theme;
import com.sharedledger.domain.user.entity.User;
import com.sharedledger.domain.user.entity.UserSetting;
import com.sharedledger.domain.user.entity.UserStatus;
import com.sharedledger.domain.user.repository.UserRepository;
import com.sharedledger.domain.user.repository.UserSettingRepository;
import com.sharedledger.support.IntegrationTest;

import jakarta.persistence.EntityManager;

/** 엔티티 ↔ 스키마 매핑을 저장 → flush → clear → 재조회로 검증한다. */
@IntegrationTest
@Transactional
class EntityMappingTest {

    @Autowired private EntityManager em;
    @Autowired private UserRepository userRepository;
    @Autowired private UserSettingRepository userSettingRepository;
    @Autowired private BookRepository bookRepository;
    @Autowired private BookMemberRepository bookMemberRepository;
    @Autowired private BookInvitationRepository invitationRepository;
    @Autowired private CategoryRepository categoryRepository;
    @Autowired private PaymentMethodRepository paymentMethodRepository;
    @Autowired private TransactionRepository transactionRepository;
    @Autowired private BudgetRepository budgetRepository;
    @Autowired private SettlementRepository settlementRepository;
    @Autowired private AuditLogRepository auditLogRepository;
    @Autowired private RefreshTokenRepository refreshTokenRepository;

    private final Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);

    @Test
    void 사용자는_이메일이_정규화되고_생성_수정_시각이_기록된다() {
        User saved = userRepository.save(User.create("  Alice@Example.COM ", "hash", "앨리스"));
        flushAndClear();

        User found = userRepository.findByEmailAndDeletedAtIsNull("alice@example.com").orElseThrow();
        assertThat(found.getId()).isEqualTo(saved.getId());
        assertThat(found.getStatus()).isEqualTo(UserStatus.ACTIVE);
        assertThat(found.getCreatedAt()).isNotNull();
        assertThat(found.getUpdatedAt()).isNotNull();
    }

    @Test
    void 탈퇴하면_익명화되고_같은_이메일로_다시_가입할_수_있다() {
        User first = userRepository.save(User.create("dup@example.com", "hash", "처음"));
        em.flush();
        first.withdraw(now);
        em.flush();

        User second = userRepository.save(User.create("dup@example.com", "hash", "다시"));
        flushAndClear();

        User withdrawn = userRepository.findById(first.getId()).orElseThrow();
        assertThat(withdrawn.getNickname()).isEqualTo(User.WITHDRAWN_NICKNAME);
        assertThat(withdrawn.getEmail()).startsWith("withdrawn+");
        assertThat(withdrawn.isActive()).isFalse();
        assertThat(userRepository.findByEmailAndDeletedAtIsNull("dup@example.com"))
                .get().extracting(User::getId).isEqualTo(second.getId());
    }

    @Test
    void 개인_가계부와_구성원이_저장되고_조회된다() {
        User owner = userRepository.save(User.create("owner@example.com", "hash", "소유자"));
        Book personal = bookRepository.save(Book.personal(owner));
        bookMemberRepository.save(BookMember.owner(personal, owner, now));
        userSettingRepository.save(UserSetting.defaults(owner.getId()));
        flushAndClear();

        Book found = bookRepository.findByOwnerIdAndTypeAndDeletedAtIsNull(owner.getId(), BookType.PERSONAL).orElseThrow();
        assertThat(found.getName()).isEqualTo(Book.PERSONAL_BOOK_NAME);
        assertThat(found.getCurrency()).isEqualTo("KRW");
        assertThat(bookMemberRepository.findByUserIdAndStatus(owner.getId(), MemberStatus.ACTIVE))
                .singleElement().satisfies(m -> assertThat(m.isAdmin()).isTrue());
        assertThat(userSettingRepository.findById(owner.getId()))
                .get().extracting(UserSetting::getTheme).isEqualTo(Theme.SYSTEM);
    }

    @Test
    void 나간_구성원은_같은_행으로_재참여한다() {
        User admin = userRepository.save(User.create("admin@example.com", "hash", "관리자"));
        User member = userRepository.save(User.create("member@example.com", "hash", "구성원"));
        Book book = bookRepository.save(Book.shared(admin, "우리집", null, "#0C7364"));
        BookMember joined = bookMemberRepository.save(BookMember.invited(book, member, null, now));
        em.flush();

        joined.leave(now);
        em.flush();
        joined.rejoin(null, now.plusSeconds(60));
        flushAndClear();

        BookMember found = bookMemberRepository.findByBookIdAndUserId(book.getId(), member.getId()).orElseThrow();
        assertThat(found.getId()).isEqualTo(joined.getId());
        assertThat(found.isActive()).isTrue();
        assertThat(found.getLeftAt()).isNull();
    }

    @Test
    void 초대_코드로_조회된다() {
        User admin = userRepository.save(User.create("inviter@example.com", "hash", "초대자"));
        Book book = bookRepository.save(Book.shared(admin, "여행", null, null));
        invitationRepository.save(BookInvitation.forCode(book, admin, "ABCD2345EFGH", 5, now.plusSeconds(3600)));
        flushAndClear();

        BookInvitation found = invitationRepository.findByCode("ABCD2345EFGH").orElseThrow();
        assertThat(found.isUsable(now)).isTrue();
        assertThat(found.getMaxUses()).isEqualTo(5);
    }

    @Test
    void 거래는_부담_내역과_함께_저장되고_수정하면_버전이_오른다() {
        User alice = userRepository.save(User.create("a@example.com", "hash", "A"));
        User bob = userRepository.save(User.create("b@example.com", "hash", "B"));
        Book book = bookRepository.save(Book.shared(alice, "공동생활비", null, null));
        Category food = firstExpenseCategory(book);

        Transaction tx = Transaction.create(book, TransactionType.EXPENSE, Visibility.BOOK, "장보기",
                new BigDecimal("10001"), LocalDate.of(2026, 11, 9), food,
                paymentMethodRepository.findAvailableForBook(book.getId()).get(0),
                bob, alice, ShareType.EQUAL, "결제자 ≠ 작성자");
        tx.addShare(bob, null, new BigDecimal("5001"));   // 나머지 1원은 결제자 (D-11)
        tx.addShare(alice, null, new BigDecimal("5000"));
        transactionRepository.save(tx);
        flushAndClear();

        Transaction found = transactionRepository.findById(tx.getId()).orElseThrow();
        assertThat(found.getVersion()).isZero();
        assertThat(found.getAmount()).isEqualByComparingTo("10001");
        assertThat(found.getPayer().getId()).isEqualTo(bob.getId());
        assertThat(found.getAuthor().getId()).isEqualTo(alice.getId());
        assertThat(found.getShares()).extracting(TransactionShare::getShareAmount)
                .map(BigDecimal::toPlainString).containsExactlyInAnyOrder("5001.00", "5000.00");
        assertThat(found.isVisibleTo(bob.getId())).isTrue();

        found.update(TransactionType.EXPENSE, Visibility.BOOK, "장보기(수정)", found.getAmount(),
                found.getTransactionDate(), found.getCategory(), found.getPaymentMethod(), bob, ShareType.EQUAL, null);
        em.flush();
        assertThat(found.getVersion()).isEqualTo(1L);
    }

    @Test
    void 시스템_카테고리와_결제수단은_모든_가계부에서_보이고_가계부_정의는_해당_가계부에서만_보인다() {
        User owner = userRepository.save(User.create("cat@example.com", "hash", "C"));
        Book mine = bookRepository.save(Book.shared(owner, "내 것", null, null));
        Book other = bookRepository.save(Book.shared(owner, "다른 것", null, null));
        categoryRepository.save(Category.custom(mine, TransactionType.EXPENSE, "육아", "baby", null, 200));
        flushAndClear();

        assertThat(categoryRepository.findAvailableForBook(mine.getId())).hasSize(25)
                .anySatisfy(c -> assertThat(c.getName()).isEqualTo("육아"));
        assertThat(categoryRepository.findAvailableForBook(other.getId())).hasSize(24)
                .noneSatisfy(c -> assertThat(c.getName()).isEqualTo("육아"));
        assertThat(paymentMethodRepository.findAvailableForBook(mine.getId())).hasSize(4);
    }

    @Test
    void 예산은_해당_월_1일로_저장된다() {
        User owner = userRepository.save(User.create("budget@example.com", "hash", "B"));
        Book book = bookRepository.save(Book.personal(owner));
        budgetRepository.save(Budget.of(book, YearMonth.of(2026, 11), null, new BigDecimal("1500000"), owner.getId()));
        flushAndClear();

        List<Budget> budgets = budgetRepository.findByBookIdAndBudgetMonth(book.getId(), LocalDate.of(2026, 11, 1));
        assertThat(budgets).singleElement().satisfies(b -> {
            assertThat(b.isTotalBudget()).isTrue();
            assertThat(b.getMonth()).isEqualTo(YearMonth.of(2026, 11));
            assertThat(b.getAmount()).isEqualByComparingTo("1500000");
        });
    }

    @Test
    void 정산은_구성원_집계_송금항목_거래_스냅샷_JSON과_함께_저장된다() {
        User alice = userRepository.save(User.create("s1@example.com", "hash", "A"));
        User bob = userRepository.save(User.create("s2@example.com", "hash", "B"));
        Book book = bookRepository.save(Book.shared(alice, "정산", null, null));
        Transaction tx = Transaction.create(book, TransactionType.EXPENSE, Visibility.BOOK, "숙소",
                new BigDecimal("200000"), LocalDate.of(2026, 11, 1), null, null, alice, alice, ShareType.RATIO, null);
        tx.addShare(alice, new BigDecimal("40"), new BigDecimal("80000"));
        tx.addShare(bob, new BigDecimal("60"), new BigDecimal("120000"));
        transactionRepository.save(tx);

        Settlement settlement = Settlement.request(book, alice, LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30),
                new BigDecimal("200000"), null);
        settlement.addMember(alice.getId(), new BigDecimal("200000"), new BigDecimal("80000"));
        settlement.addMember(bob.getId(), BigDecimal.ZERO, new BigDecimal("120000"));
        settlement.addItem(bob.getId(), alice.getId(), new BigDecimal("120000"));
        settlement.addTransactionSnapshot(new SettlementTransaction.Snapshot(tx.getId(), "숙소", new BigDecimal("200000"),
                LocalDate.of(2026, 11, 1), alice.getId(), null, ShareType.RATIO, List.of(
                new SettlementTransaction.ShareSnapshot(alice.getId(), new BigDecimal("40"), new BigDecimal("80000")),
                new SettlementTransaction.ShareSnapshot(bob.getId(), new BigDecimal("60"), new BigDecimal("120000")))));
        settlementRepository.save(settlement);
        em.flush();
        tx.lockBy(settlement.getId());
        flushAndClear();

        Settlement found = settlementRepository.findById(settlement.getId()).orElseThrow();
        assertThat(found.locksTransactions()).isTrue();
        assertThat(found.getMembers()).extracting(m -> m.getBalance().toPlainString())
                .containsExactlyInAnyOrder("120000.00", "-120000.00");
        assertThat(found.getItems()).singleElement().satisfies(i -> {
            assertThat(i.getFromUserId()).isEqualTo(bob.getId());
            assertThat(i.getAmount()).isEqualByComparingTo("120000");
        });
        assertThat(found.getTransactions()).singleElement().satisfies(s -> {
            assertThat(s.getShares()).hasSize(2);
            assertThat(s.getShares().get(1).userId()).isEqualTo(bob.getId());
            assertThat(s.getShares().get(1).ratio()).isEqualByComparingTo("60");
            assertThat(s.getShares().get(1).amount()).isEqualByComparingTo("120000");
        });
        assertThat(transactionRepository.findById(tx.getId()).orElseThrow().isLocked()).isTrue();
    }

    @Test
    void 감사로그_JSON과_Refresh_Token이_저장된다() {
        User user = userRepository.save(User.create("audit@example.com", "hash", "감사"));
        AuditLog log = auditLogRepository.save(AuditLog.of(user.getId(), null, "TRANSACTION_UPDATED", "TRANSACTION", 1L,
                Map.of("before", Map.of("title", "a"), "after", Map.of("title", "b")), "127.0.0.1", "JUnit"));
        RefreshToken token = refreshTokenRepository.save(RefreshToken.issue(user.getId(), "a".repeat(64),
                UUID.randomUUID(), now.plusSeconds(3600), "JUnit", "127.0.0.1"));
        flushAndClear();

        AuditLog foundLog = auditLogRepository.findById(log.getId()).orElseThrow();
        assertThat(foundLog.getCreatedAt()).isNotNull();
        assertThat(foundLog.getDetail()).containsKeys("before", "after");
        assertThat(refreshTokenRepository.findByTokenHash("a".repeat(64)))
                .get().satisfies(t -> {
                    assertThat(t.getId()).isEqualTo(token.getId());
                    assertThat(t.isActive(now)).isTrue();
                });
    }

    private Category firstExpenseCategory(Book book) {
        return categoryRepository.findAvailableForBook(book.getId()).stream()
                .filter(c -> c.getType() == TransactionType.EXPENSE)
                .findFirst().orElseThrow();
    }

    private void flushAndClear() {
        em.flush();
        em.clear();
    }
}
