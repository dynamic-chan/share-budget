package com.sharedledger.domain.book.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.sharedledger.domain.book.entity.Book;
import com.sharedledger.domain.book.entity.BookType;

import jakarta.persistence.LockModeType;

public interface BookRepository extends JpaRepository<Book, Long> {

    Optional<Book> findByIdAndDeletedAtIsNull(Long id);

    /** 사용자의 개인 가계부 (사용자당 1개) */
    Optional<Book> findByOwnerIdAndTypeAndDeletedAtIsNull(Long ownerId, BookType type);

    /**
     * 구성원·권한 변경을 가계부 단위로 직렬화한다.
     * 예: 관리자 두 명이 동시에 서로를 강등하면 관리자가 0명이 되는 경합을 막는다.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from Book b where b.id = :id and b.deletedAt is null")
    Optional<Book> findActiveByIdForUpdate(@Param("id") Long id);
}
