package com.sharedledger.domain.user.dto;

import java.time.Instant;

import com.sharedledger.domain.user.entity.User;

/**
 * @param email       확인된 이메일이 없는 소셜 가입자는 null (D-38)
 * @param hasPassword 비밀번호가 없으면 소셜 전용 계정 — 비밀번호 변경 대신 만들기, 탈퇴 시 비밀번호 확인 없음
 */
public record UserResponse(Long id, String email, String nickname, Long personalBookId, boolean hasPassword, Instant createdAt) {

    public static UserResponse of(User user, Long personalBookId) {
        return new UserResponse(user.getId(), user.getEmail(), user.getNickname(), personalBookId, user.hasPassword(),
                user.getCreatedAt());
    }
}
