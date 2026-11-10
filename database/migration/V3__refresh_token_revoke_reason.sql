-- =============================================================================
-- V3: Refresh Token 폐기 사유
-- 회전(ROTATED)으로 폐기된 토큰만 동시 요청 유예(30초)를 적용하고,
-- 탈취 감지·로그아웃·비밀번호 변경 등으로 폐기된 토큰은 유예 없이 거절하기 위함 (STEP 3)
-- =============================================================================

ALTER TABLE refresh_tokens ADD COLUMN revoke_reason VARCHAR(20);

-- 기존에 폐기된 토큰은 사유를 알 수 없으므로 LOGOUT 으로 간주한다
UPDATE refresh_tokens SET revoke_reason = 'LOGOUT' WHERE revoked_at IS NOT NULL;

ALTER TABLE refresh_tokens
    ADD CONSTRAINT ck_refresh_tokens_revoke_reason CHECK (
        revoke_reason IS NULL
        OR revoke_reason IN ('ROTATED', 'LOGOUT', 'REUSE_DETECTED', 'PASSWORD_CHANGED', 'WITHDRAWN', 'ACCOUNT_INACTIVE')),
    ADD CONSTRAINT ck_refresh_tokens_revoked CHECK ((revoked_at IS NULL) = (revoke_reason IS NULL));

COMMENT ON COLUMN refresh_tokens.revoke_reason IS '폐기 사유. ROTATED 만 재사용 유예 대상';
