package com.sharedledger.global.error;

import lombok.Getter;

/**
 * 비즈니스 규칙 위반을 나타내는 예외. Service 계층에서 던지고 {@link GlobalExceptionHandler} 가 응답으로 변환한다.
 */
@Getter
public class BusinessException extends RuntimeException {

    private final ErrorCode errorCode;

    public BusinessException(ErrorCode errorCode) {
        super(errorCode.getMessage());
        this.errorCode = errorCode;
    }

    /** 사용자에게 보여줄 메시지를 상황에 맞게 바꿀 때 사용한다. 내부 정보(쿼리, 다른 사용자 데이터)를 넣지 않는다. */
    public BusinessException(ErrorCode errorCode, String message) {
        super(message);
        this.errorCode = errorCode;
    }
}
