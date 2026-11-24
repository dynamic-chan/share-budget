package com.sharedledger.domain.auth.service;

import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import com.sharedledger.global.mail.MailService;
import com.sharedledger.global.util.LogMasking;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 가입 이메일 인증 메일 발송 (D-50).
 * 토큰이 DB 에 커밋된 뒤에만, 요청 스레드 밖에서 보낸다 — 메일 서버가 느려도 가입·로그인 응답이 늦어지지 않게.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class EmailVerificationMailer {

    /** 서비스가 커밋 후 메일을 보내도록 남기는 이벤트. rawToken 은 메일 링크에만 쓰고 저장하지 않는다 */
    public record EmailVerificationRequested(String email, String nickname, String rawToken, long ttlHours) {
    }

    private final MailService mailService;

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void send(EmailVerificationRequested event) {
        String link = mailService.publicUrl() + "/verify-email#token=" + event.rawToken();
        String text = """
                %s님, 같이가에 가입해 주셔서 고맙습니다.

                아래 링크를 누르면 이메일 인증이 끝나고 가계부를 쓸 수 있습니다. 링크는 %d시간 동안 한 번만 쓸 수 있습니다.

                %s

                직접 가입하지 않았다면 이 메일을 무시하세요. 인증하지 않은 계정은 쓸 수 없습니다.
                """.formatted(event.nickname(), event.ttlHours(), link);
        try {
            mailService.send(event.email(), "[같이가] 이메일 인증 안내", text);
        } catch (RuntimeException e) {
            // 응답은 이미 나갔다. 사용자는 인증 화면에서 다시 보낼 수 있으므로 기록만 남긴다
            log.error("이메일 인증 메일 발송 실패: to={}", LogMasking.email(event.email()), e);
        }
    }
}
