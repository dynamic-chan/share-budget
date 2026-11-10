package com.sharedledger.domain.invitation.service;

import java.security.SecureRandom;
import java.util.Locale;

import org.springframework.stereotype.Component;

/**
 * 초대 코드: 혼동되는 문자(0/O, 1/I)를 뺀 32자 집합에서 10자 = 50bit 난수.
 * 만료일·사용 횟수 제한과 함께 쓰므로 추측 공격에 충분하다. 사람이 직접 입력할 수 있는 길이를 유지한다.
 */
@Component
public class InvitationCodeGenerator {

    static final String ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    static final int LENGTH = 10;

    private final SecureRandom random = new SecureRandom();

    public String generate() {
        StringBuilder sb = new StringBuilder(LENGTH);
        for (int i = 0; i < LENGTH; i++) {
            sb.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
        }
        return sb.toString();
    }

    /** 사용자가 입력한 코드 정규화: 공백·하이픈 제거, 대문자 */
    public static String normalize(String code) {
        return code == null ? "" : code.replaceAll("[\\s-]", "").toUpperCase(Locale.ROOT);
    }
}
