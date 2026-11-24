package com.sharedledger.global.security;

import com.sharedledger.domain.user.entity.UserRole;

/**
 * 인증된 요청의 주체 (Access Token 의 sub·role·ev). 컨트롤러에서 {@link CurrentUser} 로 받는다.
 *
 * @param emailVerified 이메일 인증을 마쳤는지 (D-50). false 면 인증 화면에 필요한 API 만 쓸 수 있다
 */
public record AuthUser(Long id, UserRole role, boolean emailVerified) {

    /** 이메일 인증을 마친 사용자에게 주는 권한. SecurityConfig 가 대부분의 API 에 요구한다 */
    public static final String EMAIL_VERIFIED_AUTHORITY = "EMAIL_VERIFIED";
}
