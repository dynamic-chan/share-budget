package com.sharedledger.db;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import com.sharedledger.support.IntegrationTest;

/** Flyway 마이그레이션 결과 검증. (엔티티 ↔ 스키마 일치는 ddl-auto=validate 로 컨텍스트 기동 시 검증된다) */
@IntegrationTest
class SchemaMigrationTest {

    private static final List<String> EXPECTED_TABLES = List.of(
            "users", "books", "book_invitations", "book_members", "categories", "payment_methods",
            "settlements", "recurring_transactions", "transactions", "transaction_shares",
            "settlement_members", "settlement_items", "settlement_transactions", "budgets",
            "attachments", "notifications", "user_settings", "audit_logs", "refresh_tokens", "password_reset_tokens", "email_verification_tokens", "user_social_accounts",
            "import_batches", "merchant_category_rules", "book_hidden_categories", "budget_months");

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void 설계한_26개_테이블이_ledger_스키마에_생성된다() {
        List<String> tables = jdbc.queryForList("""
                SELECT table_name FROM information_schema.tables
                WHERE table_schema = 'ledger' AND table_type = 'BASE TABLE'
                  AND table_name <> 'flyway_schema_history'
                """, String.class);

        assertThat(tables).containsExactlyInAnyOrderElementsOf(EXPECTED_TABLES);
    }

    @Test
    void 모든_마이그레이션이_순서대로_성공한다() {
        List<Map<String, Object>> history = jdbc.queryForList(
                "SELECT version, success FROM ledger.flyway_schema_history WHERE version IS NOT NULL ORDER BY installed_rank");

        assertThat(history).extracting(row -> row.get("version")).containsExactly("1", "2", "3", "4", "5", "6", "7", "8", "9", "10");
        assertThat(history).allSatisfy(row -> assertThat(row.get("success")).isEqualTo(true));
    }

    @Test
    void 시스템_공통_카테고리와_기본_결제수단이_등록된다() {
        Integer expense = jdbc.queryForObject(
                "SELECT count(*) FROM ledger.categories WHERE book_id IS NULL AND type = 'EXPENSE'", Integer.class);
        Integer income = jdbc.queryForObject(
                "SELECT count(*) FROM ledger.categories WHERE book_id IS NULL AND type = 'INCOME'", Integer.class);
        List<String> methods = jdbc.queryForList(
                "SELECT name FROM ledger.payment_methods WHERE book_id IS NULL ORDER BY sort_order", String.class);

        assertThat(expense).isEqualTo(17);
        assertThat(income).isEqualTo(7);
        assertThat(methods).containsExactly("현금", "체크카드", "신용카드", "계좌이체");
    }
}
