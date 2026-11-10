package com.sharedledger.global.security.ratelimit;

import java.time.Clock;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class AuthLimitConfig {

    /** 계정 잠금·IP 제한이 함께 쓰는 메모리 카운터 (키 접두어로 구분) */
    @Bean
    public FixedWindowCounter authLimitCounter(Clock clock) {
        return new FixedWindowCounter(clock);
    }
}
