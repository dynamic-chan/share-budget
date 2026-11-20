package com.sharedledger.domain.category.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.sharedledger.domain.category.entity.Category;

public interface CategoryRepository extends JpaRepository<Category, Long> {

    /** 가계부에서 쓸 수 있는 카테고리 = 시스템 공통 + 해당 가계부 사용자 정의 (삭제 제외, 세부 항목 포함) */
    @Query("""
            select c from Category c left join fetch c.parent
            where (c.book is null or c.book.id = :bookId) and c.deletedAt is null
            order by c.type, c.sortOrder, c.id
            """)
    List<Category> findAvailableForBook(@Param("bookId") Long bookId);
}
