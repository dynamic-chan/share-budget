package com.sharedledger.domain.auth.service;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import com.sharedledger.domain.user.entity.User;
import com.sharedledger.global.mail.MailService;

/**
 * 가입 이메일 인증을 받는지 (D-50).
 * 메일을 실제로 보낼 수 있을 때(SMTP 설정)만 인증을 받는다. 운영은 SMTP 없이 기동하지 않으므로 항상 받는다.
 * 메일을 로그에만 남기는 개발 환경에서는 가입하자마자 인증된 것으로 본다.
 */
@Component
public class EmailVerificationPolicy {

    private final boolean required;

    @Autowired
    public EmailVerificationPolicy(MailService mailService) {
        this(mailService.isSmtpConfigured());
    }

    protected EmailVerificationPolicy(boolean required) {
        this.required = required;
    }

    public boolean isRequired() {
        return required;
    }

    /** 서비스를 쓸 수 있는 계정인지 — 인증했거나, 인증을 받지 않는 환경 */
    public boolean isSatisfiedBy(User user) {
        return user.isEmailVerified() || !isRequired();
    }
}
