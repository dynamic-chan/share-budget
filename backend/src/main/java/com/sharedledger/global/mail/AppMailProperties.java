package com.sharedledger.global.mail;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import jakarta.validation.constraints.NotBlank;

/**
 * 서비스 메일 설정. SMTP 접속 정보는 Spring 표준 spring.mail.* (MAIL_HOST 등 환경변수).
 *
 * @param from          보내는 주소 (Gmail SMTP 는 로그인한 계정 주소여야 한다)
 * @param fromName      보내는 사람 이름
 * @param publicUrl     메일 속 링크의 기준 주소 (예: https://ledger.example.com). 끝의 / 는 없이
 * @param requireSmtp   true 면 SMTP 가 설정되지 않았을 때 기동을 멈춘다 (운영). false 면 메일 대신 로그에 남긴다 (개발)
 */
@Validated
@ConfigurationProperties(prefix = "app.mail")
public record AppMailProperties(String from, @NotBlank String fromName, @NotBlank String publicUrl, boolean requireSmtp) {
}
