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

/**
 * 카테고리. book 이 null 이면 시스템 공통 카테고리 (D-17).
 * parent 가 있으면 세부 항목(2단계, D-40) — 세부 항목은 가계부별 사용자 정의로만 만든다.
 */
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

    /** 상위 카테고리 (세부 항목일 때만). 최상위만 상위가 될 수 있다 */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "parent_id")
    private Category parent;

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

    /** 세부 항목 — 상위의 유형을 따른다 */
    public static Category child(Book book, Category parent, String name, int sortOrder) {
        Category category = custom(book, parent.getType(), name, null, null, sortOrder);
        category.parent = parent;
        return category;
    }

    public boolean isChild() {
        return parent != null;
    }

    /** 통계·예산 집계 기준이 되는 최상위 카테고리 */
    public Category top() {
        return parent == null ? this : parent;
    }

    /** 표시 이름. 세부 항목은 "상위 › 세부" */
    public String label() {
        return parent == null ? name : parent.getName() + " › " + name;
    }

    /** 표시 색. 세부 항목은 상위 색을 따른다 (null 이면 화면에서 이름으로 정함) */
    public String displayColor() {
        return parent == null ? color : parent.getColor();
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
