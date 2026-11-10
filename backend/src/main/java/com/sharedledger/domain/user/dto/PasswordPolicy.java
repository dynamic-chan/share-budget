package com.sharedledger.domain.user.dto;

/** 비밀번호 규칙. 프론트엔드 src/lib/validation.ts 와 같게 유지한다. */
public final class PasswordPolicy {

    public static final int MIN_LENGTH = 8;
    public static final int MAX_LENGTH = 64;
    /** 영문자와 숫자를 각각 1개 이상 포함 */
    public static final String PATTERN = "^(?=.*[A-Za-z])(?=.*\\d).+$";
    public static final String LENGTH_MESSAGE = "비밀번호는 8자 이상 64자 이하로 입력해 주세요.";
    public static final String PATTERN_MESSAGE = "비밀번호에 영문자와 숫자를 모두 포함해 주세요.";

    private PasswordPolicy() {
    }
}
