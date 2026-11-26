package com.sharedledger.domain.transaction.imports.parser;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.sharedledger.domain.transaction.entity.TransactionType;
import com.sharedledger.domain.transaction.imports.parser.StatementParser.ParsedRow;
import com.sharedledger.domain.transaction.imports.parser.StatementParser.Status;

/**
 * 카드 승인·은행 입출금 문자 읽기 (D-35 3단계). 붙여넣은 글에서 문자를 하나씩 나누고 날짜·금액·가맹점을 찾는다.
 * <ul>
 *   <li>문자 구분: [Web발신] 표시, 빈 줄, 또는 금액·날짜가 이미 나온 뒤 다시 나오는 카드/승인 머리줄</li>
 *   <li>금액: "12,500원" 중 누적·잔액·한도가 아닌 첫 금액. 은행 문자처럼 "원"이 없으면 입금/출금 바로 뒤 숫자</li>
 *   <li>날짜: 11/26 · 11.26 · 2026/11/26 (연도가 없으면 오늘 이전의 가장 가까운 날). 없으면 오늘로 넣고 알린다</li>
 *   <li>가맹점: 날짜·시각 뒤 글자에서 금액·일시불·이름 등을 뺀 것. 없으면 날짜 앞에서 찾는다</li>
 *   <li>승인취소·거절·환불은 {@link Status#CANCELLED}(기본 제외), 입금은 수입, 외화 결제는 읽지 않는다</li>
 * </ul>
 * 원문은 저장하지 않는다. 카드·계좌 번호는 {@link ValueParsers#cleanTitle} 이 가린다.
 */
public final class PaymentTextParser {

    public static final int MAX_TEXT_LENGTH = 20_000;

    private static final Pattern SENDER_MARK = Pattern.compile("\\[(?:Web|WEB|web|웹|국외|국제)\\s*발신\\]");
    private static final Pattern BLANK_LINES = Pattern.compile("\\n\\s*\\n");
    private static final Pattern HEADER_LINE = Pattern.compile("(카드|체크|승인|\\[[A-Za-z가-힣]{1,6}\\])");

    private static final String NUM = "(\\d{1,3}(?:,\\d{3})+|\\d+)";
    private static final Pattern WON_AMOUNT = Pattern.compile("(?<![\\d,.])" + NUM + "\\s*원");
    private static final Pattern BANK_AMOUNT = Pattern.compile("(입금|출금)\\s*" + NUM + "(?![\\d,]*\\s*원)");
    private static final Pattern NOT_PAYMENT_AMOUNT = Pattern.compile("(누적|잔액|한도|포인트|적립|가능|남은|결제\\s*예정)\\s*[:：]?\\s*$");
    private static final Pattern FOREIGN = Pattern.compile("(USD|JPY|EUR|CNY|GBP|US\\$|\\$\\s*\\d|달러|엔화|유로)");
    private static final Pattern DATE = Pattern.compile(
            "(?<![\\d/.\\-])(?:(20\\d{2})[/.\\-])?(\\d{1,2})[/.\\-](\\d{1,2})(?![\\d/.\\-])(?:\\s*(\\d{1,2}):(\\d{2}))?");
    private static final Pattern CANCELLED = Pattern.compile("(취소|거절|환불)");
    private static final Pattern BANK_KIND = Pattern.compile("[가-힣]{0,6}(입금|출금)");
    private static final Pattern INCOME = Pattern.compile("입금");
    private static final Pattern EXPENSE = Pattern.compile("(출금|승인|결제|사용)");
    private static final Pattern TRAILER = Pattern.compile("(총\\s*누적|누적|잔액|사용\\s*가능|한도|포인트|적립|결제\\s*예정).*", Pattern.DOTALL);

    /** 가맹점 후보에서 지울 조각 */
    private static final Pattern[] NOISE = {
            WON_AMOUNT,
            Pattern.compile("(?<!\\d)\\d{1,2}:\\d{2}(?!\\d)"),          // 시각
            Pattern.compile("(USD|JPY|EUR|CNY|GBP|US\\$|\\$)\\s*[\\d,.]+"), // 외화 금액
            Pattern.compile("(일시불|할부\\s*\\d*\\s*(개월)?|\\d+\\s*개월|무이자)"),
            Pattern.compile("\\S*\\*\\S*"),                       // 홍*동, 1234**5678 처럼 가린 이름·번호
            Pattern.compile("\\S+님"),
            Pattern.compile("\\S*(카드|체크)\\S*"),
            Pattern.compile("(승인\\s*취소|승인\\s*거절|승인|취소|거절|체크|신용|해외)"),
            Pattern.compile("\\[[^\\]]{0,10}\\]|\\([^)]{0,10}\\)"),
            Pattern.compile("(?<=^|\\s)\\d[\\d,\\-]*(?=\\s|$)"),     // 남은 숫자 덩어리
    };

    private PaymentTextParser() {
    }

    public static List<ParsedRow> parse(String text, LocalDate today) {
        List<ParsedRow> rows = new ArrayList<>();
        int number = 0;
        for (String message : split(text)) {
            Optional<ParsedRow> row = parseMessage(++number, message, today);
            if (row.isPresent()) {
                rows.add(row.get());
            } else {
                number--;   // 금액·날짜가 모두 없는 조각(인사말 등)은 문자로 세지 않는다
            }
        }
        return rows;
    }

    /** 붙여넣은 글을 문자 하나씩으로 나눈다 */
    static List<String> split(String text) {
        if (text == null) return List.of();
        String normalized = text.replace("\r\n", "\n").replace('\r', '\n').replace(' ', ' ');
        List<String> messages = new ArrayList<>();
        for (String bySender : SENDER_MARK.split(normalized)) {
            for (String chunk : BLANK_LINES.split(bySender)) {
                splitByHeader(chunk, messages);
            }
        }
        return messages;
    }

    /** 빈 줄 없이 붙은 문자들: 금액과 날짜가 이미 나온 뒤 카드/승인 머리줄이 다시 나오면 새 문자로 본다 */
    private static void splitByHeader(String chunk, List<String> out) {
        StringBuilder current = new StringBuilder();
        for (String line : chunk.split("\n")) {
            String soFar = current.toString();
            if (HEADER_LINE.matcher(line).find() && WON_AMOUNT.matcher(soFar).find() && DATE.matcher(soFar).find()) {
                addIfNotBlank(out, soFar);
                current.setLength(0);
            }
            current.append(line).append('\n');
        }
        addIfNotBlank(out, current.toString());
    }

    private static void addIfNotBlank(List<String> out, String s) {
        if (!s.isBlank()) out.add(s.strip());
    }

    private static Optional<ParsedRow> parseMessage(int number, String message, LocalDate today) {
        Optional<BigDecimal> amount = findAmount(message);
        // 날짜처럼 보여도 날짜가 아닌 것(외화 금액 12.99 등)은 건너뛰고 처음 나오는 진짜 날짜를 쓴다
        Matcher date = DATE.matcher(message);
        LocalDate found = null;
        while (found == null && date.find()) {
            found = toDate(date, today).orElse(null);
        }
        boolean hasDate = found != null;
        if (amount.isEmpty() && !hasDate) return Optional.empty();

        TransactionType type = INCOME.matcher(message).find() && !EXPENSE.matcher(message).find()
                ? TransactionType.INCOME : TransactionType.EXPENSE;
        LocalDate day = hasDate ? found : today;
        String title = findMerchant(message, hasDate ? date : null);
        if (title.isEmpty()) {
            // 상대 이름이 없는 은행 문자: "전자금융출금" 같은 적요라도 쓴다
            Matcher bankKind = BANK_KIND.matcher(message);
            if (bankKind.find()) title = bankKind.group().strip();
        }

        if (FOREIGN.matcher(message).find()) {
            return Optional.of(invalid(number, day, title, type, "원화가 아닌 결제는 직접 입력해 주세요."));
        }
        if (amount.isEmpty() || amount.get().signum() <= 0) {
            return Optional.of(invalid(number, day, title, type, "금액을 찾지 못했어요."));
        }
        if (day == null) {
            return Optional.of(invalid(number, null, title, type, "날짜를 읽지 못했어요."));
        }
        if (title.isEmpty()) {
            return Optional.of(invalid(number, day, "", type, "가게 이름을 찾지 못했어요. 직접 입력해 주세요."));
        }
        if (CANCELLED.matcher(message).find()) {
            return Optional.of(new ParsedRow(number, day, title, amount.get(), type, Status.CANCELLED, "취소·거절된 결제예요."));
        }
        String note = hasDate ? null : "문자에 날짜가 없어 오늘 날짜로 넣었어요.";
        return Optional.of(new ParsedRow(number, day, title, amount.get(), type, Status.OK, note));
    }

    private static ParsedRow invalid(int number, LocalDate day, String title, TransactionType type, String message) {
        return new ParsedRow(number, day, title.isEmpty() ? "결제 문자" : title, null, type, Status.INVALID, message);
    }

    /** 누적·잔액·한도가 아닌 첫 "…원" 금액. 없으면 입금/출금 바로 뒤 숫자(은행 문자) */
    static Optional<BigDecimal> findAmount(String message) {
        Matcher m = WON_AMOUNT.matcher(message);
        while (m.find()) {
            String before = message.substring(Math.max(0, m.start() - 8), m.start());
            if (!NOT_PAYMENT_AMOUNT.matcher(before).find()) {
                return Optional.of(new BigDecimal(m.group(1).replace(",", "")));
            }
        }
        Matcher bank = BANK_AMOUNT.matcher(message);
        if (bank.find()) return Optional.of(new BigDecimal(bank.group(2).replace(",", "")));
        return Optional.empty();
    }

    private static Optional<LocalDate> toDate(Matcher m, LocalDate today) {
        String text = m.group(1) != null ? m.group(1) + "/" + m.group(2) + "/" + m.group(3) : m.group(2) + "/" + m.group(3);
        return ValueParsers.parseDate(text, today);
    }

    /** 날짜·시각 뒤에서 찾고, 없으면 날짜 앞에서 찾는다 */
    static String findMerchant(String message, Matcher date) {
        if (date != null) {
            String after = firstMeaningfulLine(TRAILER.matcher(message.substring(date.end())).replaceFirst(""));
            if (!after.isEmpty()) return after;
            String before = lastMeaningfulLine(message.substring(0, date.start()));
            if (!before.isEmpty()) return before;
            return "";
        }
        return firstMeaningfulLine(TRAILER.matcher(message).replaceFirst(""));
    }

    private static String firstMeaningfulLine(String text) {
        for (String line : text.split("\n")) {
            String cleaned = clean(line);
            if (!cleaned.isEmpty()) return cleaned;
        }
        return "";
    }

    private static String lastMeaningfulLine(String text) {
        String[] lines = text.split("\n");
        for (int i = lines.length - 1; i >= 0; i--) {
            String cleaned = clean(lines[i]);
            if (!cleaned.isEmpty()) return cleaned;
        }
        return "";
    }

    private static String clean(String line) {
        String s = line;
        for (Pattern p : NOISE) s = p.matcher(s).replaceAll(" ");
        s = s.replaceAll("[\\s,.:·/|\\-]+", " ").strip();
        // 입금/출금만 남았으면 가맹점이 아니다
        if (s.matches("(전자금융|인터넷|모바일|타행|대체)?\\s*(입금|출금)")) return "";
        return ValueParsers.cleanTitle(s);
    }
}
