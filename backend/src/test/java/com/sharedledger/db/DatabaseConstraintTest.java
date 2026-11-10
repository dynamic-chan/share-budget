package com.sharedledger.db;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import com.sharedledger.support.IntegrationTest;

/**
 * DB 제약조건이 핵심 정책을 강제하는지 검증한다 (서비스 검증이 뚫려도 DB 가 최종 방어선).
 * 각 테스트는 트랜잭션 안에서 실행되고 롤백된다. 실패하는 SQL 은 테스트마다 마지막에 한 번만 실행한다.
 */
@IntegrationTest
@Transactional
class DatabaseConstraintTest {

    @Autowired
    private JdbcTemplate jdbc;

    private long alice;
    private long bob;
    private long sharedBook;

    @BeforeEach
    void setUp() {
        alice = insertUser("alice@example.com");
        bob = insertUser("bob@example.com");
        sharedBook = insertBook(alice, "SHARED");
    }

    @Nested
    @DisplayName("사용자·가계부·구성원")
    class UserAndBook {

        @Test
        void 활성_사용자끼리는_이메일이_중복될_수_없다() {
            assertThatThrownBy(() -> insertUser("alice@example.com"))
                    .isInstanceOf(DataIntegrityViolationException.class);
        }

        @Test
        void 탈퇴한_사용자의_이메일은_재사용할_수_있다() {
            jdbc.update("UPDATE ledger.users SET status = 'WITHDRAWN', deleted_at = now() WHERE id = ?", alice);

            assertThatCode(() -> insertUser("alice@example.com")).doesNotThrowAnyException();
        }

        @Test
        void 이메일은_소문자로만_저장된다() {
            assertThatThrownBy(() -> insertUser("Carol@Example.com"))
                    .isInstanceOf(DataIntegrityViolationException.class);
        }

        @Test
        void 사용자당_개인_가계부는_하나뿐이다() {
            insertBook(bob, "PERSONAL");

            assertThatThrownBy(() -> insertBook(bob, "PERSONAL"))
                    .isInstanceOf(DataIntegrityViolationException.class);
        }

        @Test
        void 공유_가계부는_여러_개_만들_수_있다() {
            assertThatCode(() -> {
                insertBook(alice, "SHARED");
                insertBook(alice, "SHARED");
            }).doesNotThrowAnyException();
        }

        @Test
        void 같은_가계부에_같은_사용자가_중복_가입할_수_없다() {
            insertMember(sharedBook, bob, "MEMBER");

            assertThatThrownBy(() -> insertMember(sharedBook, bob, "MEMBER"))
                    .isInstanceOf(DataIntegrityViolationException.class);
        }

        @Test
        void 나간_구성원은_left_at이_있어야_한다() {
            long memberId = insertMember(sharedBook, bob, "MEMBER");

            assertThatThrownBy(() -> jdbc.update("UPDATE ledger.book_members SET status = 'LEFT' WHERE id = ?", memberId))
                    .isInstanceOf(DataIntegrityViolationException.class);
        }
    }

    @Nested
    @DisplayName("거래·부담 내역")
    class Transactions {

        @Test
        void 금액은_0보다_커야_한다() {
            assertThatThrownBy(() -> insertTx("EXPENSE", "BOOK", "0", alice, alice, "EQUAL"))
                    .isInstanceOf(DataIntegrityViolationException.class);
        }

        @Test
        void 수입에는_부담_방식이_없다() {
            assertThatThrownBy(() -> insertTx("INCOME", "BOOK", "1000", alice, alice, "EQUAL"))
                    .isInstanceOf(DataIntegrityViolationException.class);
        }

        @Test
        void 지출에는_부담_방식이_필수다() {
            assertThatThrownBy(() -> insertTx("EXPENSE", "BOOK", "1000", alice, alice, null))
                    .isInstanceOf(DataIntegrityViolationException.class);
        }

        @Test
        void BOOK_거래는_작성자와_결제자가_다를_수_있다() {
            assertThatCode(() -> insertTx("EXPENSE", "BOOK", "1000", bob, alice, "EQUAL"))
                    .doesNotThrowAnyException();
        }

        @Test
        void PRIVATE_거래의_결제자는_작성자_본인이어야_한다() {
            assertThatThrownBy(() -> insertTx("EXPENSE", "PRIVATE", "1000", bob, alice, "EQUAL"))
                    .isInstanceOf(DataIntegrityViolationException.class);
        }

        @Test
        void PRIVATE_거래는_정산에_포함될_수_없다() {
            long tx = insertTx("EXPENSE", "PRIVATE", "1000", alice, alice, "EQUAL");
            long settlement = insertSettlement();

            assertThatThrownBy(() -> jdbc.update("UPDATE ledger.transactions SET settlement_id = ? WHERE id = ?", settlement, tx))
                    .isInstanceOf(DataIntegrityViolationException.class);
        }

        @Test
        void BOOK_지출은_정산에_포함될_수_있다() {
            long tx = insertTx("EXPENSE", "BOOK", "1000", alice, alice, "EQUAL");
            long settlement = insertSettlement();

            int updated = jdbc.update("UPDATE ledger.transactions SET settlement_id = ? WHERE id = ?", settlement, tx);

            assertThat(updated).isEqualTo(1);
        }

        @Test
        void 한_거래에_같은_부담자를_두_번_넣을_수_없다() {
            long tx = insertTx("EXPENSE", "BOOK", "1000", alice, alice, "EQUAL");
            insertShare(tx, alice, "500");

            assertThatThrownBy(() -> insertShare(tx, alice, "500"))
                    .isInstanceOf(DataIntegrityViolationException.class);
        }

        @Test
        void 비율은_0에서_100_사이여야_한다() {
            long tx = insertTx("EXPENSE", "BOOK", "1000", alice, alice, "RATIO");

            assertThatThrownBy(() -> jdbc.update(
                    "INSERT INTO ledger.transaction_shares (transaction_id, user_id, share_ratio, share_amount) VALUES (?, ?, 120, 1000)",
                    tx, alice))
                    .isInstanceOf(DataIntegrityViolationException.class);
        }
    }

    @Nested
    @DisplayName("예산·정산·토큰")
    class BudgetAndSettlement {

        @Test
        void 같은_달_전체_예산은_하나뿐이다_카테고리_NULL_포함() {
            insertTotalBudget("2026-11-01");

            assertThatThrownBy(() -> insertTotalBudget("2026-11-01"))
                    .isInstanceOf(DataIntegrityViolationException.class);
        }

        @Test
        void 예산_월은_1일이어야_한다() {
            assertThatThrownBy(() -> insertTotalBudget("2026-11-15"))
                    .isInstanceOf(DataIntegrityViolationException.class);
        }

        @Test
        void 정산_잔액은_결제액에서_부담액을_뺀_값이어야_한다() {
            long settlement = insertSettlement();

            assertThatThrownBy(() -> jdbc.update("""
                    INSERT INTO ledger.settlement_members (settlement_id, user_id, paid_amount, burden_amount, balance)
                    VALUES (?, ?, 10000, 4000, 5000)""", settlement, alice))
                    .isInstanceOf(DataIntegrityViolationException.class);
        }

        @Test
        void 자기_자신에게_송금하는_정산_항목은_만들_수_없다() {
            long settlement = insertSettlement();

            assertThatThrownBy(() -> jdbc.update(
                    "INSERT INTO ledger.settlement_items (settlement_id, from_user_id, to_user_id, amount) VALUES (?, ?, ?, 1000)",
                    settlement, alice, alice))
                    .isInstanceOf(DataIntegrityViolationException.class);
        }

        @Test
        void 완료된_정산은_완료_일시가_있어야_한다() {
            long settlement = insertSettlement();

            assertThatThrownBy(() -> jdbc.update("UPDATE ledger.settlements SET status = 'COMPLETED' WHERE id = ?", settlement))
                    .isInstanceOf(DataIntegrityViolationException.class);
        }

        @Test
        void Refresh_Token은_SHA256_hex_형식만_저장된다() {
            assertThatThrownBy(() -> jdbc.update("""
                    INSERT INTO ledger.refresh_tokens (user_id, token_hash, family_id, expires_at)
                    VALUES (?, 'plain-token-value', gen_random_uuid(), now() + interval '1 day')""", alice))
                    .isInstanceOf(DataIntegrityViolationException.class);
        }

        @Test
        void 폐기된_Refresh_Token은_폐기_사유가_있어야_한다() {
            assertThatThrownBy(() -> jdbc.update("""
                    INSERT INTO ledger.refresh_tokens (user_id, token_hash, family_id, expires_at, revoked_at)
                    VALUES (?, ?, gen_random_uuid(), now() + interval '1 day', now())""", alice, "b".repeat(64)))
                    .isInstanceOf(DataIntegrityViolationException.class);
        }
    }

    // ------------------------------------------------------------------ fixtures

    private long insertUser(String email) {
        return jdbc.queryForObject(
                "INSERT INTO ledger.users (email, password_hash, nickname) VALUES (?, 'hash', 'tester') RETURNING id",
                Long.class, email);
    }

    private long insertBook(long ownerId, String type) {
        return jdbc.queryForObject(
                "INSERT INTO ledger.books (type, name, owner_id) VALUES (?, 'book', ?) RETURNING id",
                Long.class, type, ownerId);
    }

    private long insertMember(long bookId, long userId, String role) {
        return jdbc.queryForObject(
                "INSERT INTO ledger.book_members (book_id, user_id, role) VALUES (?, ?, ?) RETURNING id",
                Long.class, bookId, userId, role);
    }

    private long insertTx(String type, String visibility, String amount, long payer, long author, String shareType) {
        return jdbc.queryForObject("""
                INSERT INTO ledger.transactions
                    (book_id, type, visibility, title, amount, transaction_date, payer_id, author_id, share_type)
                VALUES (?, ?, ?, 'tx', CAST(? AS NUMERIC), DATE '2026-11-09', ?, ?, ?) RETURNING id""",
                Long.class, sharedBook, type, visibility, amount, payer, author, shareType);
    }

    private void insertShare(long txId, long userId, String amount) {
        jdbc.update("INSERT INTO ledger.transaction_shares (transaction_id, user_id, share_amount) VALUES (?, ?, CAST(? AS NUMERIC))",
                txId, userId, amount);
    }

    private long insertSettlement() {
        return jdbc.queryForObject("""
                INSERT INTO ledger.settlements (book_id, requester_id, period_start, period_end, total_amount)
                VALUES (?, ?, DATE '2026-11-01', DATE '2026-11-30', 0) RETURNING id""",
                Long.class, sharedBook, alice);
    }

    private void insertTotalBudget(String month) {
        jdbc.update("""
                INSERT INTO ledger.budgets (book_id, budget_month, category_id, amount, created_by)
                VALUES (?, CAST(? AS DATE), NULL, 500000, ?)""", sharedBook, month, alice);
    }
}
