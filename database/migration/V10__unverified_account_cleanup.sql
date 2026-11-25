-- =============================================================================
-- V10: 인증하지 않은 가입 계정 정리 (D-53)
--  - users.email_verification_deadline: 이 시각까지 이메일 인증을 하지 않으면 계정을 지운다(탈퇴와 같이 익명화).
--    이 기능 뒤에 이메일로 가입한 계정에만 가입 시각 + 7일로 채운다.
--    NULL 이면 지우지 않는다 — 이 기능 전에 가입한 계정(데이터가 있을 수 있음), 인증한 계정, 소셜 가입 계정
--  - users.email_verification_reminded_at: 인증 안내(삭제 2일 전 알림, 기존 계정에는 한 번의 인증 요청)를 보낸 시각.
--    한 계정에 한 번만 보내려고 기록한다
--  - 이전 버전 서버와 함께 써도 되도록 컬럼 추가만 한다
-- =============================================================================

ALTER TABLE users
    ADD COLUMN email_verification_deadline   TIMESTAMPTZ,
    ADD COLUMN email_verification_reminded_at TIMESTAMPTZ;

COMMENT ON COLUMN users.email_verification_deadline IS
    '이메일 인증 기한 (D-53). 지나도록 인증하지 않으면 계정 삭제(익명화). NULL 이면 삭제하지 않는다(기존·인증·소셜 계정)';
COMMENT ON COLUMN users.email_verification_reminded_at IS
    '인증 안내 메일(삭제 2일 전 알림 또는 기존 계정 인증 요청)을 보낸 시각 (D-53). 한 번만 보낸다';

-- 정리 작업이 찾는 계정: 인증 전 + 탈퇴 전
CREATE INDEX ix_users_unverified ON users (email_verification_deadline)
    WHERE email_verified_at IS NULL AND deleted_at IS NULL;
