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
 * 비밀번호 재설정 메일 발송 (D-31).
 * 토큰이 DB 에 커밋된 뒤에만, 요청 스레드 밖에서 보낸다 — 가입된 이메일과 아닌 이메일의 응답 시간이 같아지도록.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PasswordResetMailer {

    /** 서비스가 커밋 후 메일을 보내도록 남기는 이벤트. rawToken 은 메일 링크에만 쓰고 저장하지 않는다 */
    public record PasswordResetRequested(String email, String nickname, String rawToken, long ttlMinutes) {
    }

    private final MailService mailService;

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void send(PasswordResetRequested event) {
        String link = mailService.publicUrl() + "/reset-password#token=" + event.rawToken();
        String text = """
                %s님, 같이가 비밀번호 재설정을 요청하셨습니다.

                아래 링크에서 새 비밀번호를 정해 주세요. 링크는 %d분 동안 한 번만 쓸 수 있습니다.

                %s

                직접 요청하지 않았다면 이 메일을 무시하세요. 비밀번호는 바뀌지 않습니다.
                """.formatted(event.nickname(), event.ttlMinutes(), link);
        try {
            mailService.send(event.email(), "[같이가] 비밀번호 재설정 안내", text);
        } catch (RuntimeException e) {
            // 응답은 이미 나갔다. 사용자는 다시 요청할 수 있으므로 기록만 남긴다
            log.error("비밀번호 재설정 메일 발송 실패: to={}", LogMasking.email(event.email()), e);
        }
    }
}
