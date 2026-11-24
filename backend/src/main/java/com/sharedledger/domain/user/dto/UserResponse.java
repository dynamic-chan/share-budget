package com.sharedledger.domain.user.dto;

import java.time.Instant;

import com.sharedledger.domain.user.entity.User;

/**
 * @param email       확인된 이메일이 없는 소셜 가입자는 null (D-38)
 * @param hasPassword 비밀번호가 없으면 소셜 전용 계정 — 비밀번호 변경 대신 만들기, 탈퇴 시 비밀번호 확인 없음
 * @param lastUsedBookId 마지막으로 거래를 기록한 가계부 (없으면 null). 로그인했을 때 처음 열 가계부 (D-43)
 * @param emailVerified 이메일 인증을 마쳤는지 (D-50). false 면 화면은 인증 안내만 보여 준다
 */
public record UserResponse(Long id, String email, String nickname, Long personalBookId, boolean hasPassword, Instant createdAt,
                           Long lastUsedBookId, boolean emailVerified) {

    public static UserResponse of(User user, Long personalBookId, Long lastUsedBookId, boolean emailVerified) {
        return new UserResponse(user.getId(), user.getEmail(), user.getNickname(), personalBookId, user.hasPassword(),
                user.getCreatedAt(), lastUsedBookId, emailVerified);
    }
}
