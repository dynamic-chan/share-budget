package com.sharedledger.domain.auth.oauth.entity;

import java.time.Instant;

import com.sharedledger.domain.user.entity.User;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 계정에 연결된 소셜 로그인 (D-37). 식별은 (provider, providerUserId) 로만 한다.
 * 제공자 토큰은 저장하지 않고, 연결 해제·탈퇴 시 행을 지운다.
 */
@Getter
@Entity
@Table(name = "user_social_accounts")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class UserSocialAccount {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private OAuthProvider provider;

    @Column(name = "provider_user_id", nullable = false, length = 255)
    private String providerUserId;

    /** 연결 당시 제공자가 확인한 이메일 (참고용) */
    @Column(length = 255)
    private String email;

    @Column(name = "linked_at", nullable = false)
    private Instant linkedAt;

    private UserSocialAccount(User user, OAuthProvider provider, String providerUserId, String email, Instant linkedAt) {
        this.user = user;
        this.provider = provider;
        this.providerUserId = providerUserId;
        this.email = User.normalizeEmail(email);
        this.linkedAt = linkedAt;
    }

    public static UserSocialAccount link(User user, OAuthProvider provider, String providerUserId, String verifiedEmail, Instant now) {
        return new UserSocialAccount(user, provider, providerUserId, verifiedEmail, now);
    }
}
