package com.sharedledger.domain.paymentmethod.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.sharedledger.domain.paymentmethod.entity.PaymentMethod;

public interface PaymentMethodRepository extends JpaRepository<PaymentMethod, Long> {

    /** 가계부에서 쓸 수 있는 결제 수단 = 시스템 기본 + 해당 가계부 추가분 (삭제 제외) */
    @Query("""
            select p from PaymentMethod p
            where (p.book is null or p.book.id = :bookId) and p.deletedAt is null
            order by p.sortOrder, p.id
            """)
    List<PaymentMethod> findAvailableForBook(@Param("bookId") Long bookId);
}
