package com.sharedledger.domain.transaction.imports.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.sharedledger.domain.transaction.imports.entity.ImportBatch;

/** 가져오기 묶음. 가져온 사람 본인 것만 조회한다 */
public interface ImportBatchRepository extends JpaRepository<ImportBatch, Long> {

    @Query("select b from ImportBatch b where b.id = :id and b.book.id = :bookId and b.user.id = :userId")
    Optional<ImportBatch> findMine(@Param("bookId") Long bookId, @Param("id") Long id, @Param("userId") Long userId);

    @Query("""
            select b from ImportBatch b
            where b.book.id = :bookId and b.user.id = :userId
            order by b.createdAt desc, b.id desc
            """)
    List<ImportBatch> findRecent(@Param("bookId") Long bookId, @Param("userId") Long userId, Pageable pageable);
}
