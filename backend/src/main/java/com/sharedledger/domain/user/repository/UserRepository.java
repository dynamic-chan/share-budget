package com.sharedledger.domain.user.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.sharedledger.domain.user.entity.User;

public interface UserRepository extends JpaRepository<User, Long> {

    /** 탈퇴하지 않은 사용자 중 이메일로 조회 (이메일은 소문자로 정규화해서 전달) */
    Optional<User> findByEmailAndDeletedAtIsNull(String email);

    boolean existsByEmailAndDeletedAtIsNull(String email);
}
