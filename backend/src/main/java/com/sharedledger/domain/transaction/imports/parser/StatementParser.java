package com.sharedledger.domain.transaction.imports.parser;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

import com.sharedledger.domain.transaction.entity.TransactionType;
import com.sharedledger.global.util.MoneyUtils;

/**
 * 열 지정에 따라 명세서 행을 거래 후보로 바꾼다 (순수 로직).
 * <ul>
 *   <li>빈 행·합계 행은 건너뛴다</li>
 *   <li>취소·환불(상태 열에 "취소"·"거절", 또는 음수 금액)은 {@link Status#CANCELLED} — 기본 제외</li>
 *   <li>날짜·금액을 못 읽거나 원 단위가 아닌 금액(해외 결제 등)은 {@link Status#INVALID}</li>
 *   <li>출금/입금이 따로 있는 은행 양식: 출금 = 지출, 입금 = 수입</li>
 * </ul>
 */
public final class StatementParser {

    private static final Pattern TOTAL_ROW = Pattern.compile("(합\\s*계|소\\s*계|총\\s*계|누\\s*계|total)", Pattern.CASE_INSENSITIVE);
    private static final Pattern CANCELLED = Pattern.compile("(취소|거절|환불|반품)");

    public enum Status { OK, CANCELLED, INVALID }

    /**
     * @param rowNumber 시트의 몇 번째 줄인지 (1부터, 화면 안내용)
     * @param amount    양수 금액 (취소 행은 절댓값). INVALID 면 null 일 수 있다
     */
    public record ParsedRow(int rowNumber, LocalDate date, String title, BigDecimal amount, TransactionType type,
                            Status status, String message) {
    }

    private StatementParser() {
    }

    public static List<ParsedRow> parse(List<List<String>> rows, ColumnMapping mapping, LocalDate today) {
        List<ParsedRow> result = new ArrayList<>();
        for (int r = mapping.headerRow() + 1; r < rows.size(); r++) {
            List<String> row = rows.get(r);
            if (row.stream().allMatch(String::isBlank)) continue;
            parseRow(r + 1, row, mapping, today).ifPresent(result::add);
        }
        return result;
    }

    private static Optional<ParsedRow> parseRow(int rowNumber, List<String> row, ColumnMapping m, LocalDate today) {
        String dateText = cell(row, m.date());
        String title = ValueParsers.cleanTitle(cell(row, m.title()));
        if (title.isEmpty()) title = "(내용 없음)";

        // 금액·유형
        BigDecimal amount;
        TransactionType type;
        boolean refund = false;
        if (m.amount() != null) {
            Optional<BigDecimal> parsed = ValueParsers.parseAmount(cell(row, m.amount()));
            if (parsed.isEmpty() && dateText.isBlank()) return Optional.empty();          // 머리글 반복·안내 문구
            if (parsed.isEmpty()) return invalid(rowNumber, dateText, title, "금액을 읽지 못했어요.", today);
            amount = parsed.get();
            type = kindOf(cell(row, m.kind()));
            if (amount.signum() < 0) {
                refund = true;
                amount = amount.negate();
            }
        } else {
            Optional<BigDecimal> out = ValueParsers.parseAmount(cell(row, m.withdrawal())).filter(a -> a.signum() != 0);
            Optional<BigDecimal> in = ValueParsers.parseAmount(cell(row, m.deposit())).filter(a -> a.signum() != 0);
            if (out.isEmpty() && in.isEmpty()) {
                if (dateText.isBlank()) return Optional.empty();
                return invalid(rowNumber, dateText, title, "출금·입금 금액이 없어요.", today);
            }
            if (out.isPresent() && in.isPresent()) {
                return invalid(rowNumber, dateText, title, "출금과 입금이 한 줄에 함께 있어요.", today);
            }
            type = out.isPresent() ? TransactionType.EXPENSE : TransactionType.INCOME;
            amount = out.orElseGet(in::get);
            if (amount.signum() < 0) {
                refund = true;
                amount = amount.negate();
            }
        }

        Optional<LocalDate> date = ValueParsers.parseDate(dateText, today);
        if (date.isEmpty()) {
            if (dateText.isBlank() && title.equals("(내용 없음)")) return Optional.empty();
            if (isTotalRow(row)) return Optional.empty();
            return Optional.of(new ParsedRow(rowNumber, null, title, amount, type, Status.INVALID, "날짜를 읽지 못했어요."));
        }
        if (amount.signum() == 0) return Optional.empty();
        if (!MoneyUtils.isWhole(amount)) {
            return Optional.of(new ParsedRow(rowNumber, date.get(), title, amount, type, Status.INVALID,
                    "원 단위가 아닌 금액이에요. (해외 결제는 직접 입력해 주세요)"));
        }
        if (amount.compareTo(MoneyUtils.MAX_AMOUNT) > 0) {
            return Optional.of(new ParsedRow(rowNumber, date.get(), title, amount, type, Status.INVALID, "금액이 너무 커요."));
        }
        amount = amount.setScale(0);
        if (refund || CANCELLED.matcher(cell(row, m.status())).find()) {
            return Optional.of(new ParsedRow(rowNumber, date.get(), title, amount, type, Status.CANCELLED, "취소·환불 내역이에요."));
        }
        return Optional.of(new ParsedRow(rowNumber, date.get(), title, amount, type, Status.OK, null));
    }

    private static Optional<ParsedRow> invalid(int rowNumber, String dateText, String title, String message, LocalDate today) {
        LocalDate date = ValueParsers.parseDate(dateText, today).orElse(null);
        return Optional.of(new ParsedRow(rowNumber, date, title, null, TransactionType.EXPENSE, Status.INVALID, message));
    }

    /** 입금/출금 구분 열: "입금"이면 수입, 그 밖(출금·지급·빈 칸)은 지출 */
    private static TransactionType kindOf(String value) {
        return value.contains("입금") && !value.contains("출금") ? TransactionType.INCOME : TransactionType.EXPENSE;
    }

    private static boolean isTotalRow(List<String> row) {
        return row.stream().anyMatch(c -> TOTAL_ROW.matcher(c).find());
    }

    private static String cell(List<String> row, Integer column) {
        return column == null || column >= row.size() ? "" : row.get(column);
    }
}
