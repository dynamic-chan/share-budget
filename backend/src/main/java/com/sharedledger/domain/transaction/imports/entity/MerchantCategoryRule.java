package com.sharedledger.domain.transaction.imports.entity;

import java.time.Instant;

import com.sharedledger.domain.book.entity.Book;
import com.sharedledger.domain.category.entity.Category;
import com.sharedledger.domain.user.entity.User;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 가맹점 → 카테고리 추천 규칙 (사용자·가계부별). 가져오기에서 고른 카테고리를 기억한다 */
@Getter
@Entity
@Table(name = "merchant_category_rules")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class MerchantCategoryRule {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "book_id", nullable = false)
    private Book book;

    @Column(name = "merchant_key", nullable = false, length = 100)
    private String merchantKey;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "category_id", nullable = false)
    private Category category;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public static MerchantCategoryRule of(User user, Book book, String merchantKey, Category category, Instant now) {
        MerchantCategoryRule rule = new MerchantCategoryRule();
        rule.user = user;
        rule.book = book;
        rule.merchantKey = merchantKey;
        rule.category = category;
        rule.updatedAt = now;
        return rule;
    }

    public void changeCategory(Category category, Instant now) {
        this.category = category;
        this.updatedAt = now;
    }
}
