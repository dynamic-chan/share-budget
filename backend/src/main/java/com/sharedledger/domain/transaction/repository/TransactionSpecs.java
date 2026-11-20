package com.sharedledger.domain.transaction.repository;

import java.time.LocalDate;
import java.util.Collection;
import java.util.Locale;

import org.springframework.data.jpa.domain.Specification;

import com.sharedledger.domain.category.entity.Category;

import com.sharedledger.domain.transaction.entity.Transaction;
import com.sharedledger.domain.transaction.entity.TransactionType;
import com.sharedledger.domain.transaction.entity.Visibility;

import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;

/**
 * 거래 목록 동적 조건. 값은 모두 Criteria 파라미터로 바인딩되므로 SQL Injection 이 불가능하다.
 * 모든 목록 조회는 반드시 {@link #visibleIn} 으로 시작한다 (PRIVATE 비노출, 원본 6-5).
 */
public final class TransactionSpecs {

    private static final char ESCAPE = '\\';

    private TransactionSpecs() {
    }

    /** 가계부 + 삭제 제외 + (공유 거래 OR 내가 쓴 거래) */
    public static Specification<Transaction> visibleIn(Long bookId, Long userId) {
        return (root, query, cb) -> cb.and(
                cb.equal(root.get("book").get("id"), bookId),
                cb.isNull(root.get("deletedAt")),
                cb.or(cb.equal(root.get("visibility"), Visibility.BOOK),
                        cb.equal(root.get("author").get("id"), userId)));
    }

    public static Specification<Transaction> dateBetween(LocalDate from, LocalDate to) {
        return (root, query, cb) -> cb.between(root.get("transactionDate"), from, to);
    }

    public static Specification<Transaction> type(TransactionType type) {
        return type == null ? null : (root, query, cb) -> cb.equal(root.get("type"), type);
    }

    public static Specification<Transaction> visibility(Visibility visibility) {
        return visibility == null ? null : (root, query, cb) -> cb.equal(root.get("visibility"), visibility);
    }

    /** 카테고리 필터. 최상위 카테고리를 고르면 그 세부 항목(D-40) 거래도 함께 나온다 */
    public static Specification<Transaction> categoryIn(Collection<Long> categoryIds) {
        if (categoryIds == null || categoryIds.isEmpty()) return null;
        return (root, query, cb) -> {
            Subquery<Long> children = query.subquery(Long.class);
            Root<Category> c = children.from(Category.class);
            children.select(c.get("id")).where(c.get("parent").get("id").in(categoryIds));
            return cb.or(root.get("category").get("id").in(categoryIds), root.get("category").get("id").in(children));
        };
    }

    /** 구성원 필터 = 결제자 기준 */
    public static Specification<Transaction> payer(Long userId) {
        return userId == null ? null : (root, query, cb) -> cb.equal(root.get("payer").get("id"), userId);
    }

    /** 거래명·메모 부분 일치 (대소문자 무시, LIKE 특수문자 이스케이프) */
    public static Specification<Transaction> keyword(String keyword) {
        if (keyword == null || keyword.isBlank()) return null;
        String pattern = "%" + escapeLike(keyword.trim().toLowerCase(Locale.ROOT)) + "%";
        return (root, query, cb) -> cb.or(
                cb.like(cb.lower(root.get("title")), pattern, ESCAPE),
                cb.like(cb.lower(cb.coalesce(root.get("memo"), "")), pattern, ESCAPE));
    }

    static String escapeLike(String value) {
        return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
