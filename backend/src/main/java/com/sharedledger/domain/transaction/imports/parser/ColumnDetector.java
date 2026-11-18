package com.sharedledger.domain.transaction.imports.parser;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * 머리글 이름으로 명세서 열을 알아낸다. 카드사·은행마다 양식이 달라도 머리글 이름은 대체로 비슷하다
 * (이용일자·가맹점명·이용금액, 거래일시·내용·출금액·입금액 등). 앞쪽 30행에서 날짜·내용·금액 머리글이 모두 있는
 * 첫 행을 머리글로 본다. 못 찾으면 사용자가 열을 고른다.
 * <p>
 * 금액은 할부 청구액이 아닌 이용(승인) 금액을 먼저 고른다 (V2 PRD).
 */
public final class ColumnDetector {

    static final int SCAN_ROWS = 30;

    private static final List<String> DATE = List.of("이용일자", "이용일시", "이용일", "승인일자", "승인일시", "승인일",
            "거래일자", "거래일시", "거래일", "사용일자", "사용일시", "사용일", "매출일자", "매출일", "거래날짜", "이용날짜",
            "날짜", "일자", "일시", "date");
    private static final List<String> DATE_EXCLUDE = List.of("결제", "청구", "예정", "취소일", "입금일", "출금일");

    private static final List<String> TITLE = List.of("가맹점명", "이용가맹점", "가맹점", "이용처", "사용처", "이용하신곳",
            "거래처", "상호", "기재내용", "거래내용", "내용", "받는분", "보낸분", "적요", "이용내역", "거래기록사항",
            "description", "merchant");
    private static final List<String> TITLE_EXCLUDE = List.of("번호", "주소", "전화", "업종", "사업자", "코드");

    private static final List<String> AMOUNT = List.of("이용금액", "승인금액", "거래금액", "사용금액", "매출금액", "금액",
            "결제금액", "청구금액", "amount");
    private static final List<String> AMOUNT_EXCLUDE = List.of("입금", "출금", "잔액", "할부", "수수료", "포인트", "적립",
            "할인", "이자", "원금", "회차", "개월", "외화", "달러", "usd", "환율", "현지");

    private static final List<String> WITHDRAWAL = List.of("출금액", "출금금액", "찾으신금액", "지급액", "지급금액",
            "인출금액", "출금");
    private static final List<String> DEPOSIT = List.of("입금액", "입금금액", "맡기신금액", "입금");

    private static final List<String> STATUS = List.of("취소여부", "취소구분", "승인상태", "매출상태", "거래상태", "취소", "상태");
    private static final List<String> KIND = List.of("입출금구분", "거래구분", "입출구분", "입출금", "구분");

    private ColumnDetector() {
    }

    public static Optional<ColumnMapping> detect(List<List<String>> rows) {
        for (int r = 0; r < Math.min(rows.size(), SCAN_ROWS); r++) {
            ColumnMapping mapping = mappingOf(r, rows.get(r));
            if (mapping.isComplete()) return Optional.of(mapping);
        }
        return Optional.empty();
    }

    /** 자동 인식에 실패했을 때 열 이름을 보여 줄 머리글 행 추정 (머리글 단어가 가장 많은 행, 없으면 -1) */
    public static int guessHeaderRow(List<List<String>> rows) {
        int best = -1;
        int bestScore = 1;
        for (int r = 0; r < Math.min(rows.size(), SCAN_ROWS); r++) {
            ColumnMapping m = mappingOf(r, rows.get(r));
            int score = count(m.date()) + count(m.title()) + count(m.amount()) + count(m.withdrawal()) + count(m.deposit());
            if (score > bestScore) {
                best = r;
                bestScore = score;
            }
        }
        return best;
    }

    private static ColumnMapping mappingOf(int headerRow, List<String> header) {
        Integer date = find(header, DATE, h -> excludes(h, DATE_EXCLUDE));
        Integer title = find(header, TITLE, h -> excludes(h, TITLE_EXCLUDE));
        Integer withdrawal = find(header, WITHDRAWAL, h -> !h.contains("입금") && !h.contains("구분") && !h.contains("예정"));
        Integer deposit = find(header, DEPOSIT, h -> !h.contains("출금") && !h.contains("구분") && !h.contains("예정"));
        Integer amount = withdrawal != null || deposit != null ? null : find(header, AMOUNT, h -> excludes(h, AMOUNT_EXCLUDE));
        Integer status = find(header, STATUS, h -> true);
        Integer kind = amount == null ? null : find(header, KIND, h -> !h.contains("카드") && !h.contains("할부"));
        if (kind != null && kind.equals(status)) kind = null;          // "취소구분" 은 상태 열
        if (title != null && title.equals(date)) title = null;         // 한 열을 두 역할로 쓰지 않는다
        return new ColumnMapping(headerRow, date, title, amount, withdrawal, deposit, status, kind);
    }

    /** 키워드 우선순위가 높은 열, 같으면 왼쪽 열. 한 열이 여러 역할에 쓰이지 않도록 정확히 일치하는 이름을 우선한다 */
    private static Integer find(List<String> header, List<String> keywords, Predicate<String> allowed) {
        for (String keyword : keywords) {
            Integer contains = null;
            for (int c = 0; c < header.size(); c++) {
                String h = normalize(header.get(c));
                if (h.isEmpty() || !allowed.test(h)) continue;
                if (h.equals(keyword)) return c;
                if (contains == null && h.contains(keyword)) contains = c;
            }
            if (contains != null) return contains;
        }
        return null;
    }

    private static boolean excludes(String header, List<String> words) {
        return words.stream().noneMatch(header::contains);
    }

    static String normalize(String header) {
        return header == null ? "" : header.replaceAll("\\s+", "").toLowerCase(Locale.ROOT);
    }

    private static int count(Integer column) {
        return column == null ? 0 : 1;
    }
}
