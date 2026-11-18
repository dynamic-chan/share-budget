package com.sharedledger.domain.auth.oauth.client;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.stereotype.Component;

import com.sharedledger.domain.auth.oauth.entity.OAuthProvider;

/** 키가 설정된 제공자만 모은다. 키가 없는 제공자는 버튼도 API 도 없는 것처럼 동작한다 */
@Component
public class OAuthClientRegistry {

    private final Map<OAuthProvider, OAuthClient> clients = new EnumMap<>(OAuthProvider.class);

    public OAuthClientRegistry(List<OAuthClient> all) {
        for (OAuthClient client : all) {
            if (client.isConfigured()) {
                clients.put(client.provider(), client);
            }
        }
    }

    public Optional<OAuthClient> find(OAuthProvider provider) {
        return Optional.ofNullable(clients.get(provider));
    }

    /** 사용할 수 있는 제공자 (enum 순서: 카카오, 구글) */
    public List<OAuthProvider> enabled() {
        return List.copyOf(clients.keySet());
    }
}
