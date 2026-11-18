package com.sharedledger.domain.auth.oauth.entity;

import java.util.Locale;
import java.util.Optional;

/** 간편 로그인 제공자 (D-37). 주소에는 소문자(kakao, google)로 쓴다. NAVER 는 V2.1 */
public enum OAuthProvider {
    KAKAO("카카오"),
    GOOGLE("구글");

    private final String label;

    OAuthProvider(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    public String pathName() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** 주소의 제공자 이름(kakao)을 찾는다. 모르는 이름이면 empty */
    public static Optional<OAuthProvider> fromPath(String value) {
        if (value == null) return Optional.empty();
        for (OAuthProvider provider : values()) {
            if (provider.pathName().equals(value)) return Optional.of(provider);
        }
        return Optional.empty();
    }
}
