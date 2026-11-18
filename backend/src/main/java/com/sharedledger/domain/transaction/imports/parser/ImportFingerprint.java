package com.sharedledger.domain.transaction.imports.parser;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.util.HexFormat;

import com.sharedledger.domain.transaction.entity.TransactionType;

/**
 * 가져온 행 지문 (D-36): 가계부 + 날짜 + 금액 + 유형 + 내용 + 같은 파일 안 순번의 SHA-256.
 * 순번이 있어 같은 날 같은 가게에서 같은 금액을 두 번 쓴 내역도 둘 다 들어가고,
 * 같은 파일(또는 기간이 겹치는 파일)을 다시 올리면 같은 지문이 나와 두 번 들어가지 않는다.
 */
public final class ImportFingerprint {

    private ImportFingerprint() {
    }

    public static String of(Long bookId, LocalDate date, BigDecimal amount, TransactionType type, String title,
                            int occurrence) {
        String source = bookId + "|" + date + "|" + amountKey(amount) + "|" + type.name() + "|"
                + ValueParsers.merchantKey(title) + "|" + occurrence;
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(source.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }

    /** 4500 · 4500.00 을 같은 값으로 */
    public static String amountKey(BigDecimal amount) {
        return amount.stripTrailingZeros().toPlainString();
    }
}
