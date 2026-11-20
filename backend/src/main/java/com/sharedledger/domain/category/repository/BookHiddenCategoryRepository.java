package com.sharedledger.domain.category.repository;

import java.util.Set;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.sharedledger.domain.category.entity.BookHiddenCategory;

public interface BookHiddenCategoryRepository extends JpaRepository<BookHiddenCategory, BookHiddenCategory.Key> {

    @Query("select h.categoryId from BookHiddenCategory h where h.bookId = :bookId")
    Set<Long> findCategoryIds(@Param("bookId") Long bookId);
}
