package com.sharedledger.domain.book.entity;

import com.sharedledger.domain.user.entity.User;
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

/** 가계부. 개인·공유를 한 테이블에서 관리한다 (원본 6-1). */
@Getter
@Entity
@Table(name = "books")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Book extends SoftDeletableEntity {

    public static final String PERSONAL_BOOK_NAME = "내 가계부";
    public static final String DEFAULT_CURRENCY = "KRW";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private BookType type;

    @Column(nullable = false, length = 50)
    private String name;

    @Column(length = 255)
    private String description;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "owner_id", nullable = false)
    private User owner;

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(length = 7)
    private String color;

    private Book(BookType type, String name, String description, User owner, String color) {
        this.type = type;
        this.name = name;
        this.description = description;
        this.owner = owner;
        this.currency = DEFAULT_CURRENCY;
        this.color = color;
    }

    /** 회원가입 시 자동 생성되는 개인 가계부 */
    public static Book personal(User owner) {
        return new Book(BookType.PERSONAL, PERSONAL_BOOK_NAME, null, owner, null);
    }

    public static Book shared(User creator, String name, String description, String color) {
        return new Book(BookType.SHARED, name, description, creator, color);
    }

    public boolean isPersonal() {
        return type == BookType.PERSONAL;
    }

    public boolean isShared() {
        return type == BookType.SHARED;
    }

    public void update(String name, String description, String color) {
        this.name = name;
        this.description = description;
        this.color = color;
    }
}
