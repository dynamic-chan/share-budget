package com.sharedledger.domain.user.repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.sharedledger.domain.user.entity.User;

public interface UserRepository extends JpaRepository<User, Long> {

    /** 탈퇴하지 않은 사용자 중 이메일로 조회 (이메일은 소문자로 정규화해서 전달) */
    Optional<User> findByEmailAndDeletedAtIsNull(String email);

    boolean existsByEmailAndDeletedAtIsNull(String email);

    /**
     * 인증 안내를 보낼 미인증 계정 (D-53). 아직 안내하지 않은 계정 중
     * 기한이 없는 계정(이 기능 전 가입 → 인증 요청) 또는 기한이 remindFrom 이전이고 아직 지나지 않은 계정(마지막 안내)
     *
     * @param remindFrom now + remindBefore
     */
    @Query("""
            select u.id from User u
            where u.deletedAt is null and u.emailVerifiedAt is null and u.email is not null
              and u.emailVerificationRemindedAt is null
              and (u.emailVerificationDeadline is null
                   or (u.emailVerificationDeadline <= :remindFrom and u.emailVerificationDeadline > :now))
            order by u.id
            """)
    List<Long> findUnverifiedIdsToRemind(@Param("now") Instant now, @Param("remindFrom") Instant remindFrom, Pageable page);

    /** 인증 기한이 지난 미인증 계정 (D-53). 기한이 없는 계정(이 기능 전 가입)은 지우지 않는다 */
    @Query("""
            select u.id from User u
            where u.deletedAt is null and u.emailVerifiedAt is null
              and u.emailVerificationDeadline is not null and u.emailVerificationDeadline <= :now
            order by u.id
            """)
    List<Long> findExpiredUnverifiedIds(@Param("now") Instant now, Pageable page);
}
