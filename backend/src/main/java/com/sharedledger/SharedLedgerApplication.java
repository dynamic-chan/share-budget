package com.sharedledger;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/**
 * 인증은 JWT 로 직접 처리하므로 Spring Boot 기본 인메모리 사용자(UserDetailsService) 자동 설정은 제외한다.
 */
@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
@ConfigurationPropertiesScan
public class SharedLedgerApplication {

    public static void main(String[] args) {
        SpringApplication.run(SharedLedgerApplication.class, args);
    }
}
