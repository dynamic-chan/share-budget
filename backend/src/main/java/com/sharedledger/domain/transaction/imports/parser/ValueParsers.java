package com.sharedledger.domain.transaction.imports.parser;

import java.math.BigDecimal;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 명세서 칸의 날짜·금액·내용을 읽는 순수 함수 모음 */
public final class ValueParsers {

    private static final Pattern YMD = Pattern.compile("^\\s*(\\d{4})\\s*[-./년]\\s*(\\d{1,2})\\s*[-./월]\\s*(\\d{1,2})");
    private static final Pattern COMPACT = Pattern.compile("^\\s*(\\d{4})(\\d{2})(\\d{2})(?!\\d)");
    private static final Pattern SHORT_YEAR = Pattern.compile("^\\s*(\\d{2})\\s*[-./]\\s*(\\d{1,2})\\s*[-./]\\s*(\\d{1,2})(?!\\d)");
    private static final Pattern MONTH_DAY = Pattern.compile("^\\s*(\\d{1,2})\\s*[-./월]\\s*(\\d{1,2})(?!\\d)");
    private static final Pattern NUMBER = Pattern.compile("^[+-]?\\d+(\\.\\d+)?$");
    /** 카드·계좌 번호처럼 보이는 긴 숫자열 (숫자·* 8개 이상, 사이에 - 나 공백) */
    private static final Pattern LONG_NUMBER = Pattern.compile("[0-9*](?:[0-9*]|[- ](?=[0-9*])){9,}");
    private static final Pattern SPACES = Pattern.compile("\\s+");
    private static final int MAX_TITLE = 100;

    private ValueParsers() {
    }

    /**
     * 날짜 읽기. 2026-11-03 · 2026.11.03 · 2026/11/3 · 2026년 11월 3일 · 20261103 · 26.11.03 · 11/03(연도 없음).
     * 연도가 없으면 기준일(today) 이전의 가장 가까운 날로 본다(연말에 받은 1월 내역 등).
     */
    public static Optional<LocalDate> parseDate(String value, LocalDate today) {
        if (value == null || value.isBlank()) return Optional.empty();
        Matcher m = YMD.matcher(value);
        if (m.find()) return date(int1(m), int2(m), int3(m));
        m = COMPACT.matcher(value);
        if (m.find()) return date(int1(m), int2(m), int3(m));
        m = SHORT_YEAR.matcher(value);
        if (m.find()) return date(2000 + int1(m), int2(m), int3(m));
        m = MONTH_DAY.matcher(value);
        if (m.find()) {
            Optional<LocalDate> thisYear = date(today.getYear(), int1(m), int2(m));
            if (thisYear.isPresent() && thisYear.get().isAfter(today.plusDays(1))) {
                return date(today.getYear() - 1, int1(m), int2(m));
            }
            return thisYear;
        }
        return Optional.empty();
    }

    /**
     * 금액 읽기 (부호 포함). 쉼표·원·₩·KRW·공백을 지우고, 괄호 (1,000) 와 뒤에 붙은 - 는 음수로 본다.
     * 원 단위가 아닌 소수도 그대로 돌려준다(호출하는 쪽에서 판단).
     */
    public static Optional<BigDecimal> parseAmount(String value) {
        if (value == null) return Optional.empty();
        String s = value.replace(",", "").replace("원", "").replace("₩", "").replace("￦", "")
                .replaceAll("(?i)krw", "").replaceAll("\\s+", "");
        if (s.isEmpty() || s.equals("-")) return Optional.empty();
        boolean negative = false;
        if (s.startsWith("(") && s.endsWith(")")) {
            negative = true;
            s = s.substring(1, s.length() - 1);
        } else if (s.endsWith("-")) {
            negative = true;
            s = s.substring(0, s.length() - 1);
        }
        if (!NUMBER.matcher(s).matches()) return Optional.empty();
        BigDecimal amount = new BigDecimal(s);
        return Optional.of(negative ? amount.negate() : amount);
    }

    /** 거래명: 공백 정리, 카드·계좌 번호는 뒤 4자리만, 100자 */
    public static String cleanTitle(String value) {
        if (value == null) return "";
        String s = SPACES.matcher(value).replaceAll(" ").strip();
        Matcher m = LONG_NUMBER.matcher(s);
        StringBuilder out = new StringBuilder();
        while (m.find()) {
            String digits = m.group().replaceAll("[^0-9*]", "");
            String replacement = digits.length() >= 8 ? "****" + digits.substring(digits.length() - 4) : m.group();
            m.appendReplacement(out, Matcher.quoteReplacement(replacement));
        }
        m.appendTail(out);
        String cleaned = out.toString();
        return cleaned.length() > MAX_TITLE ? cleaned.substring(0, MAX_TITLE).strip() : cleaned;
    }

    /** 가맹점 비교·카테고리 규칙 키: 공백 제거 + 소문자 */
    public static String merchantKey(String title) {
        String key = SPACES.matcher(title == null ? "" : title).replaceAll("").toLowerCase(Locale.ROOT);
        return key.length() > MAX_TITLE ? key.substring(0, MAX_TITLE) : key;
    }

    private static Optional<LocalDate> date(int year, int month, int day) {
        if (year < 2000 || year > 2100) return Optional.empty();
        try {
            return Optional.of(LocalDate.of(year, month, day));
        } catch (DateTimeException e) {
            return Optional.empty();
        }
    }

    private static int int1(Matcher m) {
        return Integer.parseInt(m.group(1));
    }

    private static int int2(Matcher m) {
        return Integer.parseInt(m.group(2));
    }

    private static int int3(Matcher m) {
        return Integer.parseInt(m.group(3));
    }
}
