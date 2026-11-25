package com.sharedledger.domain.auth.service;

import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import com.sharedledger.global.mail.MailService;
import com.sharedledger.global.util.AppTime;
import com.sharedledger.global.util.LogMasking;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 가입 이메일 인증 메일 발송 (D-50, D-53).
 * 토큰이 DB 에 커밋된 뒤에만, 요청 스레드 밖에서 보낸다 — 메일 서버가 느려도 가입·로그인 응답이 늦어지지 않게.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class EmailVerificationMailer {

    private static final DateTimeFormatter DEADLINE_FORMAT =
            DateTimeFormatter.ofPattern("M월 d일 (E) HH:mm", Locale.KOREAN).withZone(AppTime.ZONE);

    /** 어떤 안내인지 */
    public enum Kind {
        /** 가입·로그인·다시 보내기 */
        VERIFY,
        /** 인증 기한이 곧 끝나는 새 가입 계정 — 삭제 전 마지막 안내 (D-53) */
        FINAL_REMINDER,
        /** 이메일 인증이 생기기 전에 가입한 계정에 한 번 보내는 인증 요청. 계정은 지우지 않는다 (D-53) */
        EXISTING_ACCOUNT_NOTICE
    }

    /**
     * 서비스가 커밋 후 메일을 보내도록 남기는 이벤트. rawToken 은 메일 링크에만 쓰고 저장하지 않는다
     *
     * @param deadline 이 시각까지 인증하지 않으면 계정을 지운다. null 이면 지우지 않는 계정
     */
    public record EmailVerificationRequested(String email, String nickname, String rawToken, long ttlHours, Kind kind,
                                             Instant deadline) {
    }

    private final MailService mailService;

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void send(EmailVerificationRequested event) {
        String link = mailService.publicUrl() + "/verify-email#token=" + event.rawToken();
        try {
            mailService.send(event.email(), subject(event), text(event, link));
        } catch (RuntimeException e) {
            // 응답은 이미 나갔다. 사용자는 인증 화면에서 다시 보낼 수 있으므로 기록만 남긴다
            log.error("이메일 인증 메일 발송 실패: kind={}, to={}", event.kind(), LogMasking.email(event.email()), e);
        }
    }

    static String subject(EmailVerificationRequested event) {
        return switch (event.kind()) {
            case VERIFY -> "[같이가] 이메일 인증 안내";
            case FINAL_REMINDER -> "[같이가] 이메일 인증 기한이 곧 끝나요";
            case EXISTING_ACCOUNT_NOTICE -> "[같이가] 이메일 인증을 부탁드려요";
        };
    }

    static String text(EmailVerificationRequested event, String link) {
        String deadlineLine = event.deadline() == null ? "" : """

                %s까지 인증하지 않으면 가입이 취소되고 계정이 삭제됩니다.
                """.formatted(DEADLINE_FORMAT.format(event.deadline()));
        return switch (event.kind()) {
            case VERIFY -> """
                    %s님, 같이가에 가입해 주셔서 고맙습니다.

                    아래 링크를 누르면 이메일 인증이 끝나고 가계부를 쓸 수 있습니다. 링크는 %d시간 동안 한 번만 쓸 수 있습니다.

                    %s
                    %s
                    직접 가입하지 않았다면 이 메일을 무시하세요. 인증하지 않은 계정은 쓸 수 없습니다.
                    """.formatted(event.nickname(), event.ttlHours(), link, deadlineLine);
            case FINAL_REMINDER -> """
                    %s님, 같이가 이메일 인증이 아직 끝나지 않았어요.
                    %s
                    아래 링크를 누르면 인증이 끝나고 가계부를 쓸 수 있습니다. 링크는 %d시간 동안 한 번만 쓸 수 있습니다.

                    %s

                    직접 가입하지 않았다면 이 메일을 무시하세요. 기한이 지나면 이 이메일로 만든 계정은 자동으로 지워집니다.
                    """.formatted(event.nickname(), deadlineLine, event.ttlHours(), link);
            case EXISTING_ACCOUNT_NOTICE -> """
                    %s님, 같이가를 이용해 주셔서 고맙습니다.

                    계정 보호를 위해 가입 이메일 인증을 시작했어요. 인증을 마치기 전에는 로그인해도 인증 안내 화면만 보입니다.
                    지금까지 기록한 가계부와 거래는 그대로 남아 있으니, 아래 링크를 눌러 인증해 주세요.
                    링크는 %d시간 동안 한 번만 쓸 수 있고, 지나면 로그인 화면에서 인증 메일을 다시 받을 수 있습니다.

                    %s

                    같이가에 가입한 적이 없다면 누군가 이 이메일을 잘못 적은 것입니다. 이 메일을 무시해도 되고,
                    이 이메일로 같이가를 쓰려면 로그인 화면의 "비밀번호를 잊으셨나요?"로 계정을 되찾을 수 있습니다.
                    """.formatted(event.nickname(), event.ttlHours(), link);
        };
    }
}
