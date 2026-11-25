package com.sharedledger.domain.user.entity;

import java.time.Instant;
import java.util.Locale;

import com.sharedledger.global.entity.SoftDeletableEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@Entity
@Table(name = "users")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class User extends SoftDeletableEntity {

    public static final String WITHDRAWN_NICKNAME = "탈퇴한 사용자";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 확인된 이메일이 없는 소셜 가입자는 null (D-38) */
    @Column(length = 255)
    private String email;

    /** 소셜로만 가입한 계정은 null */
    @Column(name = "password_hash", length = 100)
    private String passwordHash;

    @Column(nullable = false, length = 30)
    private String nickname;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private UserRole role;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private UserStatus status;

    @Column(name = "last_login_at")
    private Instant lastLoginAt;

    /** 동의한 이용약관·개인정보처리방침 버전 (D-32). V4 이전 가입자는 null */
    @Column(name = "terms_version", length = 20)
    private String termsVersion;

    @Column(name = "terms_agreed_at")
    private Instant termsAgreedAt;

    /** 이메일 인증 시각 (D-50). null 이면 인증 전 — 로그인은 되지만 인증 화면만 쓸 수 있다 */
    @Column(name = "email_verified_at")
    private Instant emailVerifiedAt;

    /** 이메일 인증 기한 (D-53). 지나도록 인증하지 않으면 계정을 지운다. null 이면 지우지 않는다(기존·인증·소셜 계정) */
    @Column(name = "email_verification_deadline")
    private Instant emailVerificationDeadline;

    /** 인증 안내 메일(삭제 2일 전 알림, 기존 계정 인증 요청)을 보낸 시각 (D-53). 한 번만 보낸다 */
    @Column(name = "email_verification_reminded_at")
    private Instant emailVerificationRemindedAt;

    private User(String email, String passwordHash, String nickname) {
        this.email = normalizeEmail(email);
        this.passwordHash = passwordHash;
        this.nickname = nickname;
        this.role = UserRole.USER;
        this.status = UserStatus.ACTIVE;
    }

    /** @param passwordHash 이미 BCrypt 로 해시된 값 */
    public static User create(String email, String passwordHash, String nickname) {
        return new User(email, passwordHash, nickname);
    }

    /**
     * 소셜 로그인으로 가입 (D-37). 비밀번호 없이 만들고, 이메일은 제공자가 확인한 값만 받는다(없으면 null, D-38).
     * 제공자가 확인한 이메일이므로(또는 이메일이 없으므로) 따로 인증하지 않는다 (D-50).
     */
    public static User createSocial(String verifiedEmail, String nickname, Instant now) {
        User user = new User(verifiedEmail, null, nickname);
        user.emailVerifiedAt = now;
        return user;
    }

    /** 이메일은 앞뒤 공백 제거 + 소문자로 저장한다 (DB CHECK ck_users_email_lower). */
    public static String normalizeEmail(String email) {
        return email == null ? null : email.trim().toLowerCase(Locale.ROOT);
    }

    public boolean isActive() {
        return status == UserStatus.ACTIVE && !isDeleted();
    }

    public boolean hasPassword() {
        return passwordHash != null;
    }

    /** 이메일 주인임을 확인했는지 (D-50). 이메일이 없는 소셜 계정은 가입 때 인증된 것으로 기록한다 */
    public boolean isEmailVerified() {
        return emailVerifiedAt != null;
    }

    /** 인증 링크를 눌렀거나 메일로 받은 재설정 링크로 비밀번호를 정했을 때 (처음 한 번만 기록) */
    public void markEmailVerified(Instant now) {
        if (emailVerifiedAt == null) {
            this.emailVerifiedAt = now;
        }
    }

    /** 이메일 가입 직후: 이 시각까지 인증하지 않으면 계정을 지운다 (D-53) */
    public void startVerificationPeriod(Instant deadline) {
        this.emailVerificationDeadline = deadline;
    }

    /** 인증 전 계정의 인증 기한 (D-53). 인증했거나 기한이 없는 계정(기존·소셜)은 null */
    public Instant pendingVerificationDeadline() {
        return isEmailVerified() ? null : emailVerificationDeadline;
    }

    public void markVerificationReminded(Instant now) {
        this.emailVerificationRemindedAt = now;
    }

    public void changeNickname(String nickname) {
        this.nickname = nickname;
    }

    public void changePasswordHash(String passwordHash) {
        this.passwordHash = passwordHash;
    }

    public void recordLogin(Instant now) {
        this.lastLoginAt = now;
    }

    /** 이용약관·개인정보 수집·이용 동의 기록 (D-32) */
    public void agreeToTerms(String version, Instant now) {
        this.termsVersion = version;
        this.termsAgreedAt = now;
    }

    /**
     * 회원 탈퇴 (D-13): 소프트 삭제 + 개인정보 익명화. 같은 이메일로 재가입할 수 있도록 이메일을 비운다.
     * 비밀번호 해시는 어떤 입력과도 일치하지 않는 값으로 바꿔 로그인을 막는다.
     */
    public void withdraw(Instant now) {
        this.status = UserStatus.WITHDRAWN;
        this.email = "withdrawn+" + id + "@invalid";
        this.nickname = WITHDRAWN_NICKNAME;
        this.passwordHash = "!withdrawn";
        markDeleted(now);
    }
}
