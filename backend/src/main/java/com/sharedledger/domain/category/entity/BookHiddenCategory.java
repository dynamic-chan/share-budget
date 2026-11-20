package com.sharedledger.domain.category.entity;

import java.io.Serializable;
import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 가계부에서 숨긴 기본(시스템) 카테고리 (D-40). 고르기 목록에서만 빠지는 가계부 설정이라
 * 이미 기록한 거래·예산·통계에는 영향이 없다.
 */
@Getter
@Entity
@Table(name = "book_hidden_categories")
@IdClass(BookHiddenCategory.Key.class)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class BookHiddenCategory {

    @Id
    @Column(name = "book_id")
    private Long bookId;

    @Id
    @Column(name = "category_id")
    private Long categoryId;

    @Column(name = "hidden_by", nullable = false)
    private Long hiddenBy;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    public static BookHiddenCategory of(Long bookId, Long categoryId, Long hiddenBy, Instant now) {
        BookHiddenCategory hidden = new BookHiddenCategory();
        hidden.bookId = bookId;
        hidden.categoryId = categoryId;
        hidden.hiddenBy = hiddenBy;
        hidden.createdAt = now;
        return hidden;
    }

    @EqualsAndHashCode
    @NoArgsConstructor
    public static class Key implements Serializable {
        private Long bookId;
        private Long categoryId;

        public Key(Long bookId, Long categoryId) {
            this.bookId = bookId;
            this.categoryId = categoryId;
        }
    }
}
