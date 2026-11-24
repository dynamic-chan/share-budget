package com.sharedledger.domain.auth.repository;

import java.time.Instant;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.sharedledger.domain.auth.entity.EmailVerificationToken;

import jakarta.persistence.LockModeType;

public interface EmailVerificationTokenRepository extends JpaRepository<EmailVerificationToken, Long> {

    /** 같은 링크로 동시에 들어온 인증 요청을 직렬화한다 (1회용 보장) */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from EmailVerificationToken t where t.tokenHash = :tokenHash")
    Optional<EmailVerificationToken> findByTokenHashForUpdate(@Param("tokenHash") String tokenHash);

    /** 발송 간격·시간당 한도 확인용: since 이후에 만든 토큰 수 */
    long countByUserIdAndCreatedAtAfter(Long userId, Instant since);

    /** 가장 최근 발송 시각 (다시 보내기 대기 시간 안내용) */
    Optional<EmailVerificationToken> findFirstByUserIdOrderByCreatedAtDesc(Long userId);

    /** since 이후 가장 먼저 보낸 토큰 (시간당 한도가 풀리는 시각 계산용) */
    Optional<EmailVerificationToken> findFirstByUserIdAndCreatedAtAfterOrderByCreatedAtAsc(Long userId, Instant since);

    /** 인증되면 같은 사용자의 남은 링크를 모두 쓸 수 없게 한다 */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update EmailVerificationToken t set t.usedAt = :now where t.userId = :userId and t.usedAt is null")
    int invalidateAllByUserId(@Param("userId") Long userId, @Param("now") Instant now);
}
