package com.sharedledger.domain.user.dto;

import java.time.Instant;

import com.sharedledger.domain.user.entity.User;

public record UserResponse(Long id, String email, String nickname, Long personalBookId, Instant createdAt) {

    public static UserResponse of(User user, Long personalBookId) {
        return new UserResponse(user.getId(), user.getEmail(), user.getNickname(), personalBookId, user.getCreatedAt());
    }
}
