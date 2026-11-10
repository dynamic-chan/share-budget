package com.sharedledger.global.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;

/**
 * 비동기 처리 (Spring Boot 기본 applicationTaskExecutor 사용).
 * 메일 발송처럼 응답을 늦추거나 응답 시간 차이로 정보를 흘릴 수 있는 일을 요청 스레드 밖에서 한다.
 */
@EnableAsync
@Configuration
public class AsyncConfig {
}
