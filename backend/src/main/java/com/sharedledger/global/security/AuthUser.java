package com.sharedledger.global.security;

import com.sharedledger.domain.user.entity.UserRole;

/** 인증된 요청의 주체 (Access Token 의 sub·role). 컨트롤러에서 {@link CurrentUser} 로 받는다. */
public record AuthUser(Long id, UserRole role) {
}
