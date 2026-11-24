package com.sharedledger.support;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

import com.sharedledger.domain.auth.service.EmailVerificationPolicy;

/**
 * 테스트 환경에는 SMTP 가 없어 기본으로 이메일 인증을 받지 않는다 (D-50).
 * 인증 흐름을 확인하는 테스트만 {@link ToggleableEmailVerificationPolicy#setRequired} 로 켜고, 끝나면 끈다.
 */
@TestConfiguration(proxyBeanMethods = false)
public class TestEmailVerificationConfig {

    @Bean
    @Primary
    public ToggleableEmailVerificationPolicy testEmailVerificationPolicy() {
        return new ToggleableEmailVerificationPolicy();
    }

    public static class ToggleableEmailVerificationPolicy extends EmailVerificationPolicy {

        private volatile boolean required;

        ToggleableEmailVerificationPolicy() {
            super(false);
        }

        public void setRequired(boolean required) {
            this.required = required;
        }

        @Override
        public boolean isRequired() {
            return required;
        }
    }
}
