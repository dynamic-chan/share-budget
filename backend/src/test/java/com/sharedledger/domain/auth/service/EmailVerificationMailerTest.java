package com.sharedledger.domain.auth.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;

import org.junit.jupiter.api.Test;

import com.sharedledger.domain.auth.service.EmailVerificationMailer.EmailVerificationRequested;
import com.sharedledger.domain.auth.service.EmailVerificationMailer.Kind;

/** 인증 메일 문구 (D-50, D-53) */
class EmailVerificationMailerTest {

    private static final String LINK = "https://example.com/verify-email#token=abc";
    /** 2026-12-02 (수) 15:00 KST */
    private static final Instant DEADLINE = Instant.parse("2026-12-02T06:00:00Z");

    @Test
    void 새_가입_인증_메일에는_서울_시각으로_삭제_기한이_들어간다() {
        String text = EmailVerificationMailer.text(event(Kind.VERIFY, DEADLINE), LINK);

        assertThat(text).contains(LINK).contains("24시간")
                .contains("12월 2일 (수) 15:00까지 인증하지 않으면 가입이 취소되고 계정이 삭제됩니다.");
    }

    @Test
    void 마지막_안내는_제목이_다르고_기한이_들어간다() {
        EmailVerificationRequested event = event(Kind.FINAL_REMINDER, DEADLINE);

        assertThat(EmailVerificationMailer.subject(event)).contains("기한");
        assertThat(EmailVerificationMailer.text(event, LINK)).contains(LINK).contains("12월 2일 (수) 15:00까지");
    }

    @Test
    void 기존_계정_안내에는_삭제_문구가_없고_기록이_남아_있다고_알린다() {
        String text = EmailVerificationMailer.text(event(Kind.EXISTING_ACCOUNT_NOTICE, null), LINK);

        assertThat(text).contains(LINK).contains("그대로 남아").contains("비밀번호를 잊으셨나요?")
                .doesNotContain("삭제");
    }

    @Test
    void 기한이_없으면_인증_메일에도_삭제_문구가_없다() {
        assertThat(EmailVerificationMailer.text(event(Kind.VERIFY, null), LINK)).doesNotContain("삭제");
    }

    private static EmailVerificationRequested event(Kind kind, Instant deadline) {
        return new EmailVerificationRequested("a@example.com", "가나", "abc", 24, kind, deadline);
    }
}
