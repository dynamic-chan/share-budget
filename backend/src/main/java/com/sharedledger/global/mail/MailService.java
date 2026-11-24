package com.sharedledger.global.mail;

import java.io.UnsupportedEncodingException;
import java.nio.charset.StandardCharsets;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import lombok.extern.slf4j.Slf4j;

/**
 * 서비스 메일 발송 (표준 SMTP — Gmail·네이버·Resend 등 설정만 바꿔 쓴다).
 * <ul>
 *   <li>SMTP 가 설정되어 있으면(MAIL_HOST) 실제로 보낸다</li>
 *   <li>설정이 없으면 개발용으로 메일 내용을 로그에 남긴다. 운영(app.mail.require-smtp=true)에서는 기동 자체를 멈춘다
 *       — 재설정 링크 같은 비밀값이 운영 로그에 남지 않게</li>
 * </ul>
 */
@Slf4j
@Component
public class MailService {

    private final ObjectProvider<JavaMailSender> senderProvider;
    private final AppMailProperties properties;
    private final boolean smtpConfigured;

    public MailService(ObjectProvider<JavaMailSender> senderProvider, AppMailProperties properties,
                       @Value("${spring.mail.host:}") String smtpHost) {
        this.senderProvider = senderProvider;
        this.properties = properties;
        this.smtpConfigured = StringUtils.hasText(smtpHost);
        if (!smtpConfigured && properties.requireSmtp()) {
            throw new IllegalStateException("MAIL_HOST 환경변수가 설정되지 않았습니다. 운영에서는 SMTP 설정이 필요합니다 (docs/DEPLOYMENT.md).");
        }
        if (smtpConfigured && !StringUtils.hasText(properties.from())) {
            throw new IllegalStateException("MAIL_FROM(보내는 주소)이 설정되지 않았습니다.");
        }
    }

    /** SMTP 로 실제 메일을 보내는지 (아니면 개발용으로 로그에만 남긴다) */
    public boolean isSmtpConfigured() {
        return smtpConfigured;
    }

    /** 메일 속 링크의 기준 주소 */
    public String publicUrl() {
        return properties.publicUrl();
    }

    public void send(String to, String subject, String text) {
        if (!smtpConfigured) {
            log.warn("[메일 미설정 — 개발용으로 내용을 로그에 남김] to={}, subject={}\n{}", to, subject, text);
            return;
        }
        JavaMailSender sender = senderProvider.getObject();
        MimeMessage message = sender.createMimeMessage();
        try {
            MimeMessageHelper helper = new MimeMessageHelper(message, false, StandardCharsets.UTF_8.name());
            helper.setFrom(properties.from(), properties.fromName());
            helper.setTo(to);
            helper.setSubject(subject);
            helper.setText(text, false);
        } catch (MessagingException | UnsupportedEncodingException e) {
            throw new IllegalStateException("메일을 만들 수 없습니다.", e);
        }
        sender.send(message);
    }
}
