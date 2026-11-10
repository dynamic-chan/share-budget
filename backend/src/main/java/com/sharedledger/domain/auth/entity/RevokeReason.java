package com.sharedledger.domain.auth.entity;

/** Refresh Token 폐기 사유. ROTATED 만 동시 요청 유예(refresh-reuse-grace) 대상이다. */
public enum RevokeReason {
    ROTATED, LOGOUT, REUSE_DETECTED, PASSWORD_CHANGED, WITHDRAWN, ACCOUNT_INACTIVE
}
