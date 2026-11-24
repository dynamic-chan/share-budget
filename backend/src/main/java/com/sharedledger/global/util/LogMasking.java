package com.sharedledger.global.util;

import java.util.regex.Pattern;

/** 로그에 개인정보(이메일)를 그대로 남기지 않기 위한 가리기 */
public final class LogMasking {

    private static final Pattern EMAIL = Pattern.compile("([A-Za-z0-9._%+-])[A-Za-z0-9._%+-]*@([A-Za-z0-9.-]+)");

    private LogMasking() {
    }

    /** "minji@example.com" → "m***@example.com". 운영 중 어느 계정 문제인지 짐작할 정도만 남긴다 */
    public static String email(String email) {
        if (email == null) return null;
        return EMAIL.matcher(email).replaceAll("$1***@$2");
    }

    /** 문장 안의 이메일을 모두 가린다 (DB 오류 메시지의 "Key (email)=(...)" 등) */
    public static String text(String text) {
        return email(text);
    }
}
