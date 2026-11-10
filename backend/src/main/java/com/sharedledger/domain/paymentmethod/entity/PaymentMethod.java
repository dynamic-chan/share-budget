package com.sharedledger.domain.paymentmethod.entity;

import com.sharedledger.domain.book.entity.Book;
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

/** 결제 수단. 가계부 단위로 관리하며 book 이 null 이면 시스템 기본값 (D-16). */
@Getter
@Entity
@Table(name = "payment_methods")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PaymentMethod extends SoftDeletableEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "book_id")
    private Book book;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private PaymentMethodKind kind;

    @Column(nullable = false, length = 30)
    private String name;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    public static PaymentMethod custom(Book book, PaymentMethodKind kind, String name, int sortOrder) {
        PaymentMethod method = new PaymentMethod();
        method.book = book;
        method.kind = kind;
        method.name = name;
        method.sortOrder = sortOrder;
        return method;
    }

    public boolean isSystem() {
        return book == null;
    }

    public void update(PaymentMethodKind kind, String name, int sortOrder) {
        this.kind = kind;
        this.name = name;
        this.sortOrder = sortOrder;
    }
}
