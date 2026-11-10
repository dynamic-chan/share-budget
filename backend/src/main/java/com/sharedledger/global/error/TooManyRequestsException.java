package com.sharedledger.global.error;

import java.time.Duration;

import lombok.Getter;

/** 429 응답. 다시 시도할 수 있을 때까지의 시간을 Retry-After 헤더로 알려준다. */
@Getter
public class TooManyRequestsException extends BusinessException {

    private final long retryAfterSeconds;

    public TooManyRequestsException(ErrorCode errorCode, Duration retryAfter) {
        super(errorCode, messageWithWait(errorCode, retryAfter));
        this.retryAfterSeconds = Math.max(1, retryAfter.toSeconds());
    }

    private static String messageWithWait(ErrorCode errorCode, Duration retryAfter) {
        long minutes = Math.max(1, (retryAfter.toSeconds() + 59) / 60);
        return errorCode.getMessage() + " " + (retryAfter.toSeconds() < 60
                ? retryAfter.toSeconds() + "초 후 다시 시도해 주세요."
                : minutes + "분 후 다시 시도해 주세요.");
    }
}
