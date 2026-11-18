package com.sharedledger.domain.auth.oauth.client;

import java.time.Duration;

import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import com.fasterxml.jackson.databind.JsonNode;

/** 제공자 API 호출용 HTTP 클라이언트 (짧은 타임아웃 — 로그인 화면이 오래 멈추지 않게) */
@Component
public class OAuthHttp {

    private final RestClient client;

    public OAuthHttp(RestClient.Builder builder) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(5));
        factory.setReadTimeout(Duration.ofSeconds(10));
        this.client = builder.clone().requestFactory(factory).build();
    }

    public RestClient client() {
        return client;
    }

    /** JSON 필드의 문자열 값. 없거나 null·빈 값이면 null (숫자 id 도 문자열로) */
    static String text(JsonNode node, String field) {
        if (node == null) return null;
        JsonNode value = node.get(field);
        if (value == null || value.isNull()) return null;
        String text = value.asText();
        return text.isBlank() ? null : text;
    }
}
