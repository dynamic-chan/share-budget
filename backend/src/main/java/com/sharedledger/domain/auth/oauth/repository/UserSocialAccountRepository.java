package com.sharedledger.domain.auth.oauth.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import com.sharedledger.domain.auth.oauth.entity.OAuthProvider;
import com.sharedledger.domain.auth.oauth.entity.UserSocialAccount;

public interface UserSocialAccountRepository extends JpaRepository<UserSocialAccount, Long> {

    @EntityGraph(attributePaths = "user")
    Optional<UserSocialAccount> findByProviderAndProviderUserId(OAuthProvider provider, String providerUserId);

    List<UserSocialAccount> findByUserIdOrderByLinkedAtAsc(Long userId);

    Optional<UserSocialAccount> findByUserIdAndProvider(Long userId, OAuthProvider provider);

    boolean existsByUserIdAndProvider(Long userId, OAuthProvider provider);

    long countByUserId(Long userId);
}
