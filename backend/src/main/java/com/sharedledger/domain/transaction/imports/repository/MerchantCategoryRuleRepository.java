package com.sharedledger.domain.transaction.imports.repository;

import java.util.Collection;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.sharedledger.domain.transaction.imports.entity.MerchantCategoryRule;

public interface MerchantCategoryRuleRepository extends JpaRepository<MerchantCategoryRule, Long> {

    @Query("""
            select r from MerchantCategoryRule r
            where r.user.id = :userId and r.book.id = :bookId and r.merchantKey in :keys
            """)
    List<MerchantCategoryRule> findByKeys(@Param("userId") Long userId, @Param("bookId") Long bookId,
                                          @Param("keys") Collection<String> keys);

    /** 회원 탈퇴 시 */
    @Modifying(flushAutomatically = true)
    @Query("delete from MerchantCategoryRule r where r.user.id = :userId")
    int deleteAllByUserId(@Param("userId") Long userId);
}
