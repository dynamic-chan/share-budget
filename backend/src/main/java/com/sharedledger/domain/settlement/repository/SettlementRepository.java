package com.sharedledger.domain.settlement.repository;

import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.sharedledger.domain.settlement.entity.Settlement;

import jakarta.persistence.LockModeType;

public interface SettlementRepository extends JpaRepository<Settlement, Long> {

    @EntityGraph(attributePaths = {"requester"})
    Page<Settlement> findByBookId(Long bookId, Pageable pageable);

    @Query("select s from Settlement s join fetch s.requester where s.id = :id and s.book.id = :bookId")
    Optional<Settlement> findInBook(@Param("bookId") Long bookId, @Param("id") Long id);

    /** 완료·취소 상태 전이를 직렬화 */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from Settlement s where s.id = :id and s.book.id = :bookId")
    Optional<Settlement> findInBookForUpdate(@Param("bookId") Long bookId, @Param("id") Long id);
}
