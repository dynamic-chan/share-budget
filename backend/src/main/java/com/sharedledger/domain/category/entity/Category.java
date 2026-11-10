package com.sharedledger.domain.category.entity;

import com.sharedledger.domain.book.entity.Book;
import com.sharedledger.domain.transaction.entity.TransactionType;
import com.sharedledger.global.entity.SoftDeletableEntity;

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
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 카테고리. book 이 null 이면 시스템 공통 카테고리 (D-17). */
@Getter
@Entity
@Table(name = "categories")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Category extends SoftDeletableEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "book_id")
    private Book book;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TransactionType type;

    @Column(nullable = false, length = 30)
    private String name;

    @Column(length = 30)
    private String icon;

    @Column(length = 7)
    private String color;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    public static Category custom(Book book, TransactionType type, String name, String icon, String color, int sortOrder) {
        Category category = new Category();
        category.book = book;
        category.type = type;
        category.name = name;
        category.icon = icon;
        category.color = color;
        category.sortOrder = sortOrder;
        return category;
    }

    public boolean isSystem() {
        return book == null;
    }

    public void update(String name, String icon, String color, int sortOrder) {
        this.name = name;
        this.icon = icon;
        this.color = color;
        this.sortOrder = sortOrder;
    }
}
