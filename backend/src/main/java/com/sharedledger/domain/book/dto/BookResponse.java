package com.sharedledger.domain.book.dto;

import java.time.Instant;

import com.sharedledger.domain.book.entity.Book;
import com.sharedledger.domain.book.entity.BookType;
import com.sharedledger.domain.book.entity.MemberRole;

/** 가계부 요약. myRole 은 요청한 사용자의 이 가계부 내 권한. */
public record BookResponse(
        Long id,
        BookType type,
        String name,
        String description,
        String color,
        String currency,
        MemberRole myRole,
        long memberCount,
        Instant createdAt
) {

    public static BookResponse of(Book book, MemberRole myRole, long memberCount) {
        return new BookResponse(book.getId(), book.getType(), book.getName(), book.getDescription(), book.getColor(),
                book.getCurrency(), myRole, memberCount, book.getCreatedAt());
    }
}
